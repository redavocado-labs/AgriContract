import { useRef, useState } from "react"
import { useFieldArray, useForm } from "react-hook-form"
import { zodResolver } from "@hookform/resolvers/zod"
import { useQueryClient } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { useLevel2Organisations } from "@/features/level2-inspection"
import { newIdempotencyKey } from "@/shared/api/client"
import { applyServerFieldErrors, parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import { confirmReplacement, proposeReplacement } from "../api/replacement"
import {
  OFFER_SERVER_FIELD_MESSAGES,
  OFFER_SERVER_FIELDS,
  offerDefaultsFromContract,
  offerSchema,
  offerTerms,
  type OfferOutput,
  type OfferValues,
} from "../schemas/offer"
import type { Contract } from "../types/contract"
import {
  participantRole,
  replacementConflictError,
  vietnamTime,
} from "../types/presentation"
import { OfferTermsFields } from "./offer-terms-fields"

function ProposalForm({
  contract,
  onCancel,
  onSuccess,
}: {
  contract: Contract
  onCancel: () => void
  onSuccess: () => void
}) {
  const userId = useAuthStore((state) => state.userId)
  const cache = useQueryClient()
  const toast = useToast()
  const allowlist = useLevel2Organisations(Boolean(userId))
  const activeOrgs = (allowlist.data ?? []).filter((org) => org.active)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const keyRef = useRef<string | null>(null)

  const {
    register,
    control,
    setError: setFormError,
    handleSubmit,
    formState: { errors },
  } = useForm<OfferValues, unknown, OfferOutput>({
    resolver: zodResolver(offerSchema),
    defaultValues: offerDefaultsFromContract(contract),
  })
  const milestones = useFieldArray({ control, name: "milestones" })

  const submit = handleSubmit(async (values) => {
    if (!userId || busy) return
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    setBusy(true)
    setError("")
    try {
      const terms = offerTerms(values)
      if (typeof contract.terms.forceMajeureReportWindowDays === "number") {
        terms.forceMajeureReportWindowDays =
          contract.terms.forceMajeureReportWindowDays
      }
      const draft = await proposeReplacement(
        contract.id,
        { listingId: contract.listingId, terms },
        keyRef.current,
        userId
      )
      keyRef.current = null
      cache.setQueryData(["contract", userId, draft.id], draft)
      await Promise.allSettled([
        cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
        cache.invalidateQueries({ queryKey: ["contracts", userId] }),
      ])
      toast.add({
        title: "Đã gửi đề xuất thay thế hợp đồng",
        type: "success",
      })
      onSuccess()
    } catch (failure) {
      const { status } = parseApiError(failure)
      applyServerFieldErrors(
        failure,
        setFormError,
        OFFER_SERVER_FIELDS,
        OFFER_SERVER_FIELD_MESSAGES
      )
      if (status >= 400 && status < 500) {
        keyRef.current = null
      }
      setError(replacementConflictError(failure))
      if (status === 409 && userId) {
        void cache.invalidateQueries({
          queryKey: ["contract", userId, contract.id],
        })
      }
    } finally {
      setBusy(false)
    }
  })

  return (
    <form
      onSubmit={submit}
      noValidate
      className="space-y-4 rounded-sm border border-border bg-page-bg p-4"
      aria-label="Biểu mẫu đề xuất thay thế hợp đồng"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-base font-medium text-text-primary">
            Điều khoản hợp đồng thay thế
          </h3>
          <p className="text-xs text-text-secondary">
            Nguồn hàng giữ nguyên từ hợp đồng hiện tại ({contract.listingId}).
            Chỉ chỉnh lại điều khoản cần thay thế.
          </p>
        </div>
        <Button type="button" variant="ghost" disabled={busy} onClick={onCancel}>
          Đóng
        </Button>
      </div>

      <OfferTermsFields
        idPrefix="replacement"
        register={register}
        control={control}
        errors={errors}
        milestones={milestones.fields}
        appendMilestone={milestones.append}
        removeMilestone={milestones.remove}
        activeOrgs={activeOrgs}
        allowlistPending={allowlist.isPending}
        allowlistError={allowlist.isError}
        allowed={!busy}
        busy={busy}
      />

      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}

      <div className="flex flex-wrap justify-end gap-3">
        <Button
          type="button"
          variant="outline"
          disabled={busy}
          onClick={onCancel}
        >
          Huỷ
        </Button>
        <Button type="submit" disabled={busy}>
          {busy ? "Đang gửi…" : "Gửi đề xuất thay thế"}
        </Button>
      </div>
    </form>
  )
}

export function ReplacementPanel({ contract }: { contract: Contract }) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const cache = useQueryClient()
  const toast = useToast()
  const [formOpen, setFormOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const confirmKey = useRef<string | null>(null)

  if (
    contract.generation !== "coffee" ||
    contract.status !== "ACTIVE" ||
    !role ||
    contract.terminalDecision
  ) {
    return null
  }

  const now = Date.now()
  const proposal =
    contract.replacementProposal &&
    Date.parse(contract.replacementProposal.expiresAt) > now
      ? contract.replacementProposal
      : null
  const mutualOpen =
    contract.mutualTerminationProposal != null &&
    Date.parse(contract.mutualTerminationProposal.expiresAt) > now
  const usedByRole = contract.replacementProposalsUsed?.[role] ?? 0
  const maxProposals = 3
  const remaining = Math.max(0, maxProposals - usedByRole)
  const canPropose = !proposal && !mutualOpen && usedByRole < maxProposals

  async function onConfirm() {
    if (!userId || busy || !proposal) return
    if (!confirmKey.current) confirmKey.current = newIdempotencyKey()
    setBusy(true)
    setError("")
    try {
      await confirmReplacement(contract.id, confirmKey.current)
      confirmKey.current = null
      await Promise.allSettled([
        cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
        cache.invalidateQueries({
          queryKey: ["contract", userId, proposal.replacementContractId],
        }),
        cache.invalidateQueries({ queryKey: ["contracts", userId] }),
      ])
      toast.add({
        title: "Đã đồng ý thay thế hợp đồng — có thể mở bản nháp để ký OTP",
        type: "success",
      })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        confirmKey.current = null
      }
      setError(replacementConflictError(failure))
      if (status === 409) {
        void cache.invalidateQueries({
          queryKey: ["contract", userId, contract.id],
        })
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <section
      className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5"
      aria-label="Thay thế hợp đồng"
    >
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-lg">Thay thế hợp đồng</h2>
          <p className="text-sm text-text-secondary">
            Hai bên có thể thoả thuận thay thế hợp đồng hiện tại bằng bản mới có
            điều khoản cập nhật khi chưa có đợt đang giao dở dang.
          </p>
        </div>
        <StatusBadge variant="neutral">
          Lượt đề xuất thay thế: {usedByRole}/{maxProposals}
        </StatusBadge>
      </div>

      {proposal ? (
        <div className="space-y-3">
          <Banner variant={proposal.confirmedAt ? "info" : "warning"}>
            <div className="space-y-1.5">
              <p>
                {proposal.proposedBy === role
                  ? "Bạn đã đề xuất thay thế hợp đồng"
                  : proposal.proposedBy === "BUYER"
                    ? "Bên mua đã đề xuất thay thế hợp đồng"
                    : "Bên bán đã đề xuất thay thế hợp đồng"}{" "}
                (hạn xác nhận tới {vietnamTime(proposal.expiresAt)}).
              </p>
              <p className="text-xs">
                {proposal.confirmedAt
                  ? `Hai bên đã đồng ý lúc ${vietnamTime(proposal.confirmedAt)}. Mở bản nháp để thực hiện ký OTP.`
                  : "Chờ bên còn lại đồng ý thay thế trước khi mở ký OTP. Không sửa trực tiếp điều khoản trên bản nháp."}
              </p>
              <p>
                <Link
                  to={`/contracts/${encodeURIComponent(proposal.replacementContractId)}`}
                  className="font-medium underline"
                >
                  Xem bản nháp thay thế #{proposal.replacementContractId.slice(0, 8)}
                </Link>
              </p>
            </div>
          </Banner>
          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
          {proposal.proposedBy !== role && !proposal.confirmedAt && (
            <Button disabled={busy} onClick={() => void onConfirm()}>
              {busy ? "Đang xác nhận…" : "Đồng ý thay thế"}
            </Button>
          )}
        </div>
      ) : (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm text-text-secondary">
              {mutualOpen
                ? "Đang có đề nghị chấm dứt theo thoả thuận mở nên tạm ẩn nút đề xuất thay thế."
                : remaining > 0
                  ? `Bạn còn ${remaining} lượt đề xuất thay thế hợp đồng.`
                  : "Bạn đã dùng hết 3 lượt đề xuất thay thế trên hợp đồng này."}
            </p>
            {canPropose && !formOpen && (
              <Button variant="outline" onClick={() => setFormOpen(true)}>
                Đề xuất thay thế hợp đồng
              </Button>
            )}
          </div>
          {formOpen && canPropose && (
            <ProposalForm
              contract={contract}
              onCancel={() => setFormOpen(false)}
              onSuccess={() => setFormOpen(false)}
            />
          )}
        </div>
      )}
    </section>
  )
}
