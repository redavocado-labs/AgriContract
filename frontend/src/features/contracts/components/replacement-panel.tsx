import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import { confirmReplacement } from "../api/replacement"
import type { Contract } from "../types/contract"
import {
  participantRole,
  replacementConflictError,
  vietnamTime,
} from "../types/presentation"
import { ReplacementProposalForm } from "./replacement-proposal-form"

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
          <h2 className="text-h2 font-bold text-text-primary">Thay thế hợp đồng</h2>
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
            <ReplacementProposalForm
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
