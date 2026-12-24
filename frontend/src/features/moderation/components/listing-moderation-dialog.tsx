import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  listingModerationError,
  type StaffListingRow,
} from "../api/listings"
import {
  moderationKeys,
  useListingModerationMutations,
} from "../hooks/use-moderation"
import type { StaffListingAction } from "../lib/available-actions"

export function ListingModerationDialog({
  listing,
  action,
  onClose,
}: {
  listing: StaffListingRow | null
  action: StaffListingAction | null
  onClose: () => void
}) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const mutations = useListingModerationMutations()
  const [reason, setReason] = useState("")
  const [fieldError, setFieldError] = useState("")
  const [submitError, setSubmitError] = useState("")

  useEffect(() => {
    setReason("")
    setFieldError("")
    setSubmitError("")
  }, [listing?.listingId, action])

  const idempotency = useIdempotentKey(
    `${action ?? ""}:${listing?.listingId ?? ""}:${reason.trim()}`
  )

  const busy = mutations.suspend.isPending || mutations.unsuspend.isPending
  const isSuspend = action === "suspend"

  async function handleSubmit() {
    if (!listing || !action || busy) return
    const trimmed = reason.trim()
    if (trimmed.length < 1 || trimmed.length > 500) {
      setFieldError("Vui lòng nhập lý do từ 1 đến 500 ký tự.")
      return
    }
    setFieldError("")
    setSubmitError("")

    try {
      const key = idempotency.getKey()
      if (isSuspend) {
        await mutations.suspend.mutateAsync({
          listingId: listing.listingId,
          reason: trimmed,
          idempotencyKey: key,
        })
        toast.add({ title: "Đã tạm ẩn tin bán", type: "success" })
      } else {
        await mutations.unsuspend.mutateAsync({
          listingId: listing.listingId,
          reason: trimmed,
          idempotencyKey: key,
        })
        toast.add({ title: "Đã hiển thị lại tin bán", type: "success" })
      }
      idempotency.reset()
      onClose()
    } catch (error) {
      const parsed = parseApiError(error)
      if (parsed.status === 409) {
        idempotency.reset()
        void queryClient.invalidateQueries({
          queryKey: moderationKeys.listingsAll,
        })
      }
      setSubmitError(listingModerationError(error))
    }
  }

  return (
    <Modal
      open={Boolean(listing && action)}
      onOpenChange={(next) => {
        if (!next && !busy) onClose()
      }}
      title={isSuspend ? "Tạm ẩn tin bán" : "Hiển thị lại tin bán"}
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={busy}
            onClick={onClose}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            variant={isSuspend ? "destructive" : "default"}
            disabled={busy}
            onClick={() => void handleSubmit()}
            className="w-full sm:w-auto"
          >
            <span>
              {busy ? "Đang xử lý…" : isSuspend ? "Tạm ẩn" : "Hiển thị lại"}
            </span>
          </Button>
        </div>
      }
    >
      {listing && action ? (
        <div className="space-y-4">
          <Banner variant={isSuspend ? "warning" : "info"}>
            {isSuspend
              ? "Người bán sẽ nhận thông báo. Các hợp đồng đang có không bị ảnh hưởng và đề nghị mới sẽ bị từ chối."
              : "Người bán sẽ nhận thông báo. Tin bán sẽ hiển thị lại trên sàn theo trạng thái hiện có; các hợp đồng đang có không bị ảnh hưởng."}
          </Banner>

          <p className="text-body-sm font-semibold text-text-primary">
            {listing.productName}
          </p>

          <Textarea
            id="listing-moderation-reason"
            label="Lý do (1–500 ký tự)"
            required
            rows={4}
            maxLength={500}
            value={reason}
            disabled={busy}
            error={fieldError || undefined}
            placeholder={
              isSuspend
                ? "Nhập lý do tạm ẩn để gửi tới người bán…"
                : "Nhập lý do mở hiển thị lại để lưu nhật ký và gửi tới người bán…"
            }
            onChange={(e) => {
              setReason(e.target.value)
              setFieldError("")
              setSubmitError("")
            }}
          />

          <p className="text-right text-caption text-text-muted">
            {`${reason.trim().length}/500`}
          </p>

          {submitError ? (
            <Banner role="alert" variant="danger">
              {submitError}
            </Banner>
          ) : null}
        </div>
      ) : null}
    </Modal>
  )
}
