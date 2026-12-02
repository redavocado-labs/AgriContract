import type {
  CoffeeType,
  EudrStatus,
  RfqCloseReason,
  RfqMatchCriterion,
  RfqStatus,
} from "../api/rfq"

export const COFFEE_TYPE_LABEL: Record<CoffeeType, string> = {
  ROBUSTA: "Robusta",
  ARABICA: "Arabica",
}

export function rfqStatusMeta(status: RfqStatus): {
  label: string
  variant: "neutral" | "success" | "info"
} {
  switch (status) {
    case "DRAFT":
      return { label: "Bản nháp", variant: "neutral" }
    case "OPEN":
      return { label: "Đang mở tìm nguồn", variant: "success" }
    case "CLOSED":
      return { label: "Đã đóng", variant: "neutral" }
  }
}

export function rfqCloseReasonLabel(reason: RfqCloseReason): string | null {
  if (reason === "BUYER_CLOSED") return "Bên mua đã đóng"
  if (reason === "EXPIRED") return "Đã hết hạn"
  return null
}

export const MATCH_CRITERION_LABEL: Record<
  RfqMatchCriterion["criterion"],
  string
> = {
  QUALITY: "Chất lượng",
  PRICE: "Giá chào",
  AVAILABILITY_DATE: "Ngày có hàng",
  PROVINCE: "Tỉnh nguồn hàng",
  QUANTITY: "Khối lượng còn",
}

/** EUDR badge copy per docs/fe/style.md §6. */
export function eudrStatusMeta(status: EudrStatus): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "PASS":
      return { label: "Đạt sàng lọc rừng", variant: "success" }
    case "PENDING":
      return { label: "Đang xác minh biến động", variant: "warning" }
    case "NOT_PASS":
      return { label: "Chưa đạt sàng lọc EUDR", variant: "danger" }
    case "INCONCLUSIVE":
      return { label: "Chưa đủ dữ liệu", variant: "neutral" }
  }
}

export const VIETNAM_COFFEE_PROVINCES = [
  { code: "DAK_LAK", label: "Đắk Lắk" },
  { code: "LAM_DONG", label: "Lâm Đồng" },
  { code: "GIA_LAI", label: "Gia Lai" },
  { code: "DAK_NONG", label: "Đắk Nông" },
  { code: "KON_TUM", label: "Kon Tum" },
  { code: "SON_LA", label: "Sơn La" },
  { code: "QUANG_TRI", label: "Quảng Trị" },
] as const

export function provinceLabel(code: string): string {
  return (
    VIETNAM_COFFEE_PROVINCES.find((item) => item.code === code)?.label ?? code
  )
}

export function formatKg(value: number): string {
  return `${value.toLocaleString("vi-VN")} kg`
}

export function formatPercent(value: number): string {
  return `${value.toLocaleString("vi-VN", { maximumFractionDigits: 2 })} %`
}
