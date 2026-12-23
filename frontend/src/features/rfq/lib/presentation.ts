import { parseApiError } from "@/shared/api/errors"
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

const RFQ_ERROR_MESSAGES: Record<string, string> = {
  RFQ_NOT_FOUND: "Không tìm thấy yêu cầu báo giá này.",
  RFQ_NOT_OPEN: "Yêu cầu báo giá không ở trạng thái đang mở để thực hiện thao tác này.",
  RFQ_CLOSED: "Yêu cầu báo giá đã đóng nên không thể chỉnh sửa.",
  RFQ_OPEN_LIMIT:
    "Tổ chức của bạn đã đạt giới hạn số yêu cầu báo giá đang mở cùng lúc.",
  RFQ_EXPIRY_TOO_LATE:
    "Ngày hết hạn yêu cầu báo giá vượt quá thời hạn cho phép.",
  RFQ_COFFEE_TYPE_IMMUTABLE:
    "Không thể đổi loại cà phê sau khi yêu cầu báo giá đã được tạo.",
  CONVERSATION_NOT_FOUND: "Không tìm thấy cuộc trao đổi liên quan.",
  CONVERSATION_READ_ONLY: "Cuộc trao đổi đã chuyển sang chế độ chỉ đọc.",
  NOT_RFQ_OWNER: "Bạn không phải chủ sở hữu yêu cầu báo giá này.",
  OWN_LISTING: "Không thể mở trao đổi với nguồn hàng của chính tổ chức bạn.",
  LISTING_NOT_FOUND: "Nguồn hàng này không còn tồn tại.",
  ROLE_FORBIDDEN: "Tài khoản của bạn không có quyền thực hiện thao tác này.",
  NOT_ORGANIZATION_MEMBER: "Bạn chưa thuộc tổ chức hợp lệ để thực hiện thao tác này.",
  TRADE_PERMISSION_REQUIRED: "Bạn cần quyền giao dịch của tổ chức để thao tác yêu cầu báo giá.",
  ORGANIZATION_NOT_VERIFIED: "Tổ chức chưa được xác minh nên chưa thể mở yêu cầu báo giá.",
  ORGANIZATION_LOCKED: "Tổ chức hiện đang bị khoá giao dịch.",
  VALIDATION_ERROR: "Thông tin yêu cầu báo giá chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_FAILED: "Thông tin yêu cầu báo giá chưa hợp lệ. Vui lòng kiểm tra lại.",
  UNAUTHORIZED: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  FORBIDDEN: "Bạn không có quyền thực hiện thao tác với yêu cầu báo giá này.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu vừa xung đột với thao tác trước. Vui lòng tải lại trang.",
}

/** Rule C-06: map backend RFQ error codes to Vietnamese copy. */
export function rfqError(error: unknown): string {
  const { status, code } = parseApiError(error)
  if (code && RFQ_ERROR_MESSAGES[code]) return RFQ_ERROR_MESSAGES[code]
  if (status === 401) return RFQ_ERROR_MESSAGES.UNAUTHORIZED!
  if (status === 403) return RFQ_ERROR_MESSAGES.FORBIDDEN!
  if (status === 404) return RFQ_ERROR_MESSAGES.RFQ_NOT_FOUND!
  if (status === 409) {
    return "Trạng thái yêu cầu báo giá vừa thay đổi. Vui lòng tải lại trước khi thử lại."
  }
  if (status === 400 || status === 422) {
    return RFQ_ERROR_MESSAGES.VALIDATION_ERROR!
  }
  if (status >= 500) {
    return "Dịch vụ yêu cầu báo giá đang gặp sự cố. Vui lòng thử lại sau."
  }
  return "Không thể xử lý yêu cầu báo giá lúc này. Vui lòng kiểm tra kết nối và thử lại."
}
