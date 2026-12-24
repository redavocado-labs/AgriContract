import type { SellerListing } from "../api/catalog"

export interface SellerListingAvailableActions {
  canClose: boolean
  canReopen: boolean
  canEdit: boolean
}

export function availableSellerListingActions(
  listing: Pick<
    SellerListing,
    "status" | "suspended" | "closeReason" | "quantityAvailable"
  >
): SellerListingAvailableActions {
  if (listing.suspended) {
    return { canClose: false, canReopen: false, canEdit: false }
  }

  const canClose =
    listing.status === "AVAILABLE" ||
    listing.status === "PARTIALLY_COMMITTED" ||
    listing.status === "PAUSED"

  const sellerClosed =
    listing.closeReason == null || listing.closeReason === "SELLER_CLOSED"
  const hasRemainingQty =
    listing.quantityAvailable == null || listing.quantityAvailable > 0
  const canReopen =
    listing.status === "CLOSED" && sellerClosed && hasRemainingQty

  return {
    canClose,
    canReopen,
    canEdit: true,
  }
}
