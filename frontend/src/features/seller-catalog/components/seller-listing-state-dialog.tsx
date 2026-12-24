import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { useToast } from "@/shared/ui/toast"
import type { SellerListing } from "../api/catalog"
import { listingStateError } from "../api/inventory"
import { useCloseListing, useReopenListing } from "../hooks/use-seller-inventory"

export type SellerListingStateAction = "close" | "reopen"

export function SellerListingStateDialog({
  listing,
  action,
  onClose,
}: {
  listing: SellerListing | null
  action: SellerListingStateAction | null
  onClose: () => void
}) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const closeMutation = useCloseListing()
  const reopenMutation = useReopenListing()
  const [submitError, setSubmitError] = useState("")

  useEffect(() => {
    setSubmitError("")
  }, [listing?.listingId, action])

  const idempotency = useIdempotentKey(
    `${action ?? ""}:${listing?.listingId ?? ""}`
  )

  const busy = closeMutation.isPending || reopenMutation.isPending
  const isClose = action === "close"

  async function handleConfirm() {
    if (!listing || !action || busy) return
    setSubmitError("")
    try {
      const key = idempotency.getKey()
      if (isClose) {
        await closeMutation.mutateAsync({
          listingId: listing.listingId,
          idempotencyKey: key,
        })
        toast.add({ title: "Đã đóng tin bán", type: "success" })
      } else {
        await reopenMutation.mutateAsync({
          listingId: listing.listingId,
          idempotencyKey: key,
        })
        toast.add({ title: "Đã mở lại tin bán", type: "success" })
      }
      idempotency.reset()
      onClose()
    } catch (error) {
      const parsed = parseApiError(error)
      if (parsed.code === "LISTING_STATE_CONFLICT" || parsed.status === 409) {
        idempotency.reset()
        void queryClient.invalidateQueries({ queryKey: ["seller-listings"] })
      }
      setSubmitError(listingStateError(error))
    }
  }

  return (
    <Modal
      open={Boolean(listing && action)}
      onOpenChange={(next) => {
        if (!next && !busy) onClose()
      }}
      title={isClose ? "Đóng tin bán" : "Mở lại tin bán"}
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
            variant={isClose ? "destructive" : "default"}
            disabled={busy}
            onClick={() => void handleConfirm()}
            className="w-full sm:w-auto"
          >
            <span>
              {busy
                ? "Đang xử lý…"
                : isClose
                  ? "Xác nhận đóng tin"
                  : "Xác nhận mở lại"}
            </span>
          </Button>
        </div>
      }
    >
      {listing && action ? (
        <div className="space-y-4">
          <p className="text-body-sm font-semibold text-text-primary">
            {listing.productName}
          </p>
          <Banner variant={isClose ? "warning" : "info"}>
            {isClose
              ? "Ngừng nhận đề nghị mới. Đề nghị và hợp đồng đang có không bị ảnh hưởng."
              : "Tin bán sẽ mở lại nhận đề nghị mới theo khối lượng khả dụng còn lại."}
          </Banner>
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
