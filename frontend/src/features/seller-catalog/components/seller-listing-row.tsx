import { Link } from "react-router-dom"

import { formatQuantityKg } from "@/shared/lib/decimal-display"
import { Button, buttonVariants } from "@/shared/ui/button"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { SellerListing } from "../api/catalog"
import { availableSellerListingActions } from "../lib/available-actions"
import type { SellerListingStateAction } from "./seller-listing-state-dialog"

const STATUS_LABELS: Record<SellerListing["status"], string> = {
  DRAFT: "Bản nháp",
  AVAILABLE: "Đang mở bán",
  PARTIALLY_COMMITTED: "Đã giữ một phần",
  PAUSED: "Tạm dừng",
  CLOSED: "Đã đóng",
}

const STATUS_VARIANTS: Record<
  SellerListing["status"],
  "success" | "info" | "warning" | "neutral"
> = {
  DRAFT: "neutral",
  AVAILABLE: "success",
  PARTIALLY_COMMITTED: "info",
  PAUSED: "warning",
  CLOSED: "neutral",
}

export function SellerListingRow({
  listing,
  onSelectAction,
}: {
  listing: SellerListing
  onSelectAction: (
    listing: SellerListing,
    action: SellerListingStateAction
  ) => void
}) {
  const actions = availableSellerListingActions(listing)

  return (
    <div className="flex flex-col gap-3 p-4 lg:flex-row lg:items-center lg:justify-between">
      <div className="min-w-0 space-y-1.5">
        <div className="flex flex-wrap items-center gap-2">
          <span className="break-words text-body font-semibold text-text-primary">
            {listing.productName}
          </span>
          <StatusBadge variant={STATUS_VARIANTS[listing.status]}>
            {STATUS_LABELS[listing.status]}
          </StatusBadge>
          {listing.suspended ? (
            <StatusBadge variant="danger">Tin bán đang bị tạm ẩn</StatusBadge>
          ) : null}
        </div>

        <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-caption text-text-secondary">
          <span>
            <MoneyDisplay amount={listing.askingUnitPrice} />
            /kg
          </span>
          <span>·</span>
          <span className="whitespace-nowrap">
            {`Còn ${formatQuantityKg(listing.quantityAvailable)}`}
          </span>
        </div>

        {listing.suspended && listing.suspendedReason ? (
          <p className="break-words text-caption text-danger">
            {`Lý do tạm ẩn: ${listing.suspendedReason}`}
          </p>
        ) : null}
      </div>

      <div className="flex flex-wrap items-center gap-2 [&>*]:grow sm:[&>*]:grow-0">
        {actions.canClose ? (
          <Button
            type="button"
            variant="outline"
            onClick={() => onSelectAction(listing, "close")}
          >
            <span>Đóng tin bán</span>
          </Button>
        ) : null}
        {actions.canReopen ? (
          <Button
            type="button"
            variant="outline"
            onClick={() => onSelectAction(listing, "reopen")}
          >
            <span>Mở lại tin bán</span>
          </Button>
        ) : null}
        <Link
          to={`/listings/${encodeURIComponent(listing.listingId)}`}
          className={buttonVariants({ variant: "outline" })}
        >
          <span>Xem tin bán</span>
        </Link>
      </div>
    </div>
  )
}
