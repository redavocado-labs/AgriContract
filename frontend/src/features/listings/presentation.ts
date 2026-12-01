import type { Listing } from "./api/listings"

const statusLabels: Record<string, string> = {
  AVAILABLE: "Đang mở bán",
  PARTIALLY_COMMITTED: "Đã giữ một phần",
  CLOSED: "Đã đóng",
  PAUSED: "Tạm dừng",
  DRAFT: "Bản nháp",
}

type ListingBadgeVariant = "success" | "info" | "warning" | "neutral"

const statusVariants: Record<string, ListingBadgeVariant> = {
  AVAILABLE: "success",
  PARTIALLY_COMMITTED: "info",
  PAUSED: "warning",
  CLOSED: "neutral",
  DRAFT: "neutral",
}

export function listingStatusLabel(status: string) {
  const label = Object.hasOwn(statusLabels, status) ? statusLabels[status] : undefined
  return label ?? "Chưa xác định"
}

export function listingStatusVariant(status: string): ListingBadgeVariant {
  const variant = Object.hasOwn(statusVariants, status)
    ? statusVariants[status]
    : undefined
  return variant ?? "neutral"
}

export function canReserveListing(listing: Listing) {
  return (
    (listing.status === "AVAILABLE" || listing.status === "PARTIALLY_COMMITTED") &&
    listing.commodity === "COFFEE" &&
    listing.declaredQualitySpec != null &&
    listing.quantityAvailable != null &&
    listing.minOrderQuantity != null &&
    listing.quantityAvailable > 0 &&
    listing.quantityAvailable >= listing.minOrderQuantity
  )
}

export function listingQuantity(value: number | null | undefined) {
  return value == null ? "Chưa có thông tin" : `${value.toLocaleString("vi-VN")} kg`
}

export function listingPriceUnit(unit: string | null | undefined) {
  return unit === "KG" ? "₫/kg" : "₫"
}
