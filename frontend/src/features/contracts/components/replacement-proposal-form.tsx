import { useRef, useState } from "react"
import { useFieldArray, useForm } from "react-hook-form"
import { zodResolver } from "@hookform/resolvers/zod"
import { useQueryClient } from "@tanstack/react-query"
import { useLevel2Organisations } from "@/features/level2-inspection"
import { newIdempotencyKey } from "@/shared/api/client"
import { applyServerFieldErrors, parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { useToast } from "@/shared/ui/toast"
import { proposeReplacement } from "../api/replacement"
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
import { replacementConflictError } from "../types/presentation"
import { OfferTermsFields } from "./offer-terms-fields"

export function ReplacementProposalForm({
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
