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

const REGION_COORDS: ReadonlyArray<{
  keywords: string[]
  label: string
  coordinates: [number, number] // [lng, lat] GeoJSON order
}> = [
  { keywords: ["ea kar"], label: "Ea Kar, Đắk Lắk", coordinates: [108.45, 12.82] },
  { keywords: ["cu mgar", "cư m’gar", "cư m'gar", "cu m'gar"], label: "Cư M’gar, Đắk Lắk", coordinates: [108.08, 12.83] },
  { keywords: ["buon ma thuot", "buôn ma thuột"], label: "Buôn Ma Thuột, Đắk Lắk", coordinates: [108.0378, 12.6667] },
  { keywords: ["dak lak", "đắk lắk", "đắc lắc"], label: "Đắk Lắk", coordinates: [108.05, 12.71] },
  { keywords: ["da lat", "đà lạt", "cau dat", "cầu đất"], label: "Đà Lạt, Lâm Đồng", coordinates: [108.4583, 11.9404] },
  { keywords: ["bao loc", "bảo lộc"], label: "Bảo Lộc, Lâm Đồng", coordinates: [107.8077, 11.548] },
  { keywords: ["di linh"], label: "Di Linh, Lâm Đồng", coordinates: [108.074, 11.584] },
  { keywords: ["lam dong", "lâm đồng"], label: "Lâm Đồng", coordinates: [108.1429, 11.5753] },
  { keywords: ["pleiku", "gia lai"], label: "Gia Lai", coordinates: [108.0005, 13.9833] },
  { keywords: ["gia nghia", "gia nghĩa", "dak nong", "đắk nông"], label: "Đắk Nông", coordinates: [107.6907, 12.0033] },
  { keywords: ["kon tum"], label: "Kon Tum", coordinates: [108.0005, 14.3497] },
  { keywords: ["son la", "sơn la"], label: "Sơn La", coordinates: [103.9188, 21.3256] },
  { keywords: ["khe sanh", "quang tri", "quảng trị"], label: "Khe Sanh, Quảng Trị", coordinates: [106.7333, 16.6333] },
]

export function regionCoordinates(
  regionText?: string | null,
  warehouseLocation?: string | null
): { label: string; coordinates: [number, number] } {
  const haystack = `${regionText ?? ""} ${warehouseLocation ?? ""}`.toLowerCase()
  for (const entry of REGION_COORDS) {
    if (entry.keywords.some((kw) => haystack.includes(kw))) {
      return { label: regionText || entry.label, coordinates: entry.coordinates }
    }
  }
  return {
    label: regionText || warehouseLocation || "Tây Nguyên",
    coordinates: [108.05, 12.6667],
  }
}

/**
 * Image URLs a listing may show: https, or an uploaded image of our own gateway, which is http on a local stack (issue 839).
 * Anything else (http elsewhere, data:) is dropped, so a listing cannot point the page at it.
 */
export function isShowableProductImage(url: string): boolean {
  const gateway = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/+$/, "")
  return (
    url.startsWith("https://") ||
    (gateway !== "" && url.startsWith(`${gateway}/api/v1/product-images/`))
  )
}
