import { parseApiError } from "@/shared/api/errors"
import type {
  EscrowDirection,
  EscrowFundType,
  EscrowPositionStatus,
} from "../api/escrow"

export const MAX_STATEMENT_RANGE_DAYS = 366

export type EscrowBadgeTone =
  | "info"
  | "success"
  | "locked"
  | "warning"
  | "danger"
  | "neutral"

export const ESCROW_DIRECTION_META: Record<
  EscrowDirection,
  { label: string; tone: EscrowBadgeTone; sign: "positive" | "negative" | "neutral" }
> = {
  LOCKED: { label: "Khoá vào ký quỹ", tone: "locked", sign: "neutral" },
  IN: { label: "Nhận về", tone: "success", sign: "positive" },
  OUT: { label: "Trả cho bên kia", tone: "warning", sign: "negative" },
}

export const ESCROW_ENTRY_TYPE_LABELS: Record<string, string> = {
  LOCK_BUYER_DEPOSIT: "Khoá cọc bên mua",
  LOCK_SELLER_DEPOSIT: "Khoá cọc bên bán",
  LOCK_MILESTONE: "Khoá tiền đợt giao",
  RELEASE_TO_SELLER: "Trả cho bên bán",
  REFUND_TO_BUYER: "Hoàn cho bên mua",
  DEPOSIT_FORFEITURE: "Khấu trừ cọc",
  CONTRACTUAL_PENALTY: "Phạt vi phạm",
  DAMAGES_COMPENSATION: "Bồi thường thiệt hại",
}

export const ESCROW_FUND_TYPE_LABELS: Record<EscrowFundType, string> = {
  BUYER_DEPOSIT: "Cọc bên mua",
  SELLER_DEPOSIT: "Cọc bên bán",
  MILESTONE_PAYMENT: "Tiền đợt giao",
}

export const ESCROW_POSITION_STATUS_META: Record<
  EscrowPositionStatus,
  { label: string; tone: EscrowBadgeTone }
> = {
  NOT_REQUESTED: { label: "Chưa khoá", tone: "neutral" },
  LOCK_PENDING: { label: "Đang khoá", tone: "info" },
  LOCKED: { label: "Đang giữ", tone: "locked" },
  LOCK_FAILED: { label: "Khoá lỗi", tone: "danger" },
  PAYOUT_PENDING: { label: "Đang chi trả", tone: "warning" },
  CLOSED: { label: "Đã xong", tone: "success" },
}

export const DEPOSIT_ROLE_LABELS: Record<"BUYER" | "SELLER", string> = {
  BUYER: "Cọc bên mua",
  SELLER: "Cọc bên bán",
}

export function escrowDirectionMeta(direction: EscrowDirection) {
  return ESCROW_DIRECTION_META[direction]
}

export function escrowEntryTypeLabel(entryType: string): string {
  return ESCROW_ENTRY_TYPE_LABELS[entryType] ?? "Giao dịch khác"
}

export function escrowFundTypeLabel(fundType: string): string {
  if (Object.hasOwn(ESCROW_FUND_TYPE_LABELS, fundType)) {
    return ESCROW_FUND_TYPE_LABELS[fundType as EscrowFundType]
  }
  return "Giao dịch khác"
}

/** A lock already names its fund ("Khoá cọc bên mua"), so the fund is only added to the other entries. */
export function escrowEntryDescription(
  entryType: string,
  fundType: string
): string {
  const label = escrowEntryTypeLabel(entryType)
  return entryType.startsWith("LOCK_")
    ? label
    : `${label} · ${escrowFundTypeLabel(fundType)}`
}

export function escrowPositionStatusMeta(status: EscrowPositionStatus) {
  return ESCROW_POSITION_STATUS_META[status]
}

export function shortContractCode(contractId: string): string {
  return `HĐ ${contractId.slice(0, 8)}`
}

const DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/

export function nextCalendarDate(dateString: string): string {
  const match = DATE_PATTERN.exec(dateString.trim())
  if (!match) return dateString
  const year = Number(match[1])
  const month = Number(match[2])
  const day = Number(match[3])
  const next = new Date(Date.UTC(year, month - 1, day + 1))
  const y = next.getUTCFullYear()
  const m = String(next.getUTCMonth() + 1).padStart(2, "0")
  const d = String(next.getUTCDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

export function ictStartOfDay(dateString: string): string {
  return `${dateString.trim()}T00:00:00+07:00`
}

export function ictStartOfNextDay(dateString: string): string {
  return `${nextCalendarDate(dateString)}T00:00:00+07:00`
}

export function ictDateRangeBounds(
  fromDate: string,
  toDate: string
): { from: string; to: string } {
  return {
    from: ictStartOfDay(fromDate),
    to: ictStartOfNextDay(toDate),
  }
}

export function validateIctDateRange(
  fromDate: string,
  toDate: string,
  maxDays?: number
): string | null {
  if (!fromDate || !toDate) {
    return "Vui lòng chọn đầy đủ ngày bắt đầu và ngày kết thúc."
  }
  if (!DATE_PATTERN.test(fromDate) || !DATE_PATTERN.test(toDate)) {
    return "Định dạng ngày chưa hợp lệ."
  }
  const { from, to } = ictDateRangeBounds(fromDate, toDate)
  const fromMs = Date.parse(from)
  const toMs = Date.parse(to)
  if (!Number.isFinite(fromMs) || !Number.isFinite(toMs) || fromMs >= toMs) {
    return "Ngày bắt đầu phải nhỏ hơn hoặc bằng ngày kết thúc."
  }
  if (maxDays !== undefined) {
    const spanDays = (toMs - fromMs) / 86_400_000
    if (spanDays > maxDays) {
      return `Khoảng thời gian sao kê tối đa là ${maxDays} ngày.`
    }
  }
  return null
}

export function isContractEscrowNotFound(failure: unknown): boolean {
  const { code, status } = parseApiError(failure)
  return status === 404 || code === "CONTRACT_ESCROW_NOT_FOUND"
}

const ERROR_BY_CODE: Record<string, string> = {
  BANK_LEDGER_UNAVAILABLE:
    "Chưa đọc được sổ cái ngân hàng. Vui lòng thử lại sau.",
  VALIDATION_ERROR:
    "Thông tin lọc hoặc khoảng thời gian chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_FAILED:
    "Thông tin lọc hoặc khoảng thời gian chưa hợp lệ. Vui lòng kiểm tra lại.",
  NETWORK_ERROR:
    "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.",
}

export function escrowErrorMessage(failure: unknown): string {
  const { code, status } = parseApiError(failure)
  if (Object.hasOwn(ERROR_BY_CODE, code)) {
    return ERROR_BY_CODE[code] ?? "Không thể tải thông tin ký quỹ lúc này."
  }
  if (status === 503) {
    return "Chưa đọc được sổ cái ngân hàng. Vui lòng thử lại sau."
  }
  if (status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  if (status === 403) {
    return "Bạn không có quyền xem thông tin ký quỹ này."
  }
  if (status === 400) {
    return "Thông tin lọc hoặc khoảng thời gian chưa hợp lệ. Vui lòng kiểm tra lại."
  }
  if (status >= 500) {
    return "Dịch vụ ký quỹ đang tạm gián đoạn. Vui lòng thử lại sau."
  }
  return "Chưa tải được dữ liệu ký quỹ. Vui lòng thử lại sau."
}
