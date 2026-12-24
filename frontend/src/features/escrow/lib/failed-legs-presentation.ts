import { parseApiError } from "@/shared/api/errors"
import type { FailedMoneyLegKind } from "../api/failed-legs"
import type { EscrowBadgeTone } from "./presentation"

export const FAILED_LEG_KIND_META: Record<
  FailedMoneyLegKind,
  { label: string; tone: EscrowBadgeTone }
> = {
  DEPOSIT_LOCK: { label: "Khoá cọc", tone: "locked" },
  REMEDY_LEG: { label: "Lệnh chế tài", tone: "danger" },
  SETTLEMENT_LEG: { label: "Lệnh thanh toán", tone: "warning" },
}

export function failedLegKindMeta(kind: FailedMoneyLegKind) {
  return FAILED_LEG_KIND_META[kind]
}

/**
 * Failure reason codes produced by bank-service / recorded in escrow-service.
 * Unknown raw bank strings always map to a generic Vietnamese explanation (C-06).
 */
export const FAILED_LEG_REASON_LABELS: Record<string, string> = {
  INSUFFICIENT_BALANCE: "Tài khoản không đủ số dư",
  SYSTEM_LOCKED: "Hệ thống ngân hàng đang bị khoá khẩn cấp",
  SYSTEM_LOCK_ACTIVE: "Hệ thống ngân hàng đang bị khoá khẩn cấp",
  KILL_SWITCH_ACTIVE: "Hệ thống ngân hàng đang bị khoá khẩn cấp",
}

export const FALLBACK_FAILED_LEG_REASON =
  "Ngân hàng từ chối hoặc không phản hồi"

export function failedLegReasonLabel(rawReason: string | null | undefined): string {
  if (!rawReason) return FALLBACK_FAILED_LEG_REASON
  const normalized = rawReason.trim()
  return FAILED_LEG_REASON_LABELS[normalized] ?? FALLBACK_FAILED_LEG_REASON
}

const RETRY_ERROR_BY_CODE: Record<string, string> = {
  REMEDY_RETRY_NOT_ALLOWED:
    "Hợp đồng không ở trạng thái cho phép gửi lại lệnh chế tài.",
  DEPOSIT_LOCK_RETRY_NOT_ALLOWED:
    "Hợp đồng không ở trạng thái cho phép gửi lại lệnh khoá cọc.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu gửi lại này vừa được tiếp nhận trước đó. Vui lòng kiểm tra lại hàng đợi.",
  BANK_LEDGER_UNAVAILABLE:
    "Chưa đọc được sổ cái ngân hàng. Vui lòng thử lại sau.",
  NETWORK_ERROR:
    "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.",
}

export function failedLegRetryErrorMessage(failure: unknown): string {
  const { code, status } = parseApiError(failure)
  if (Object.hasOwn(RETRY_ERROR_BY_CODE, code)) {
    return RETRY_ERROR_BY_CODE[code] ?? "Không thể gửi lại lệnh tiền lúc này."
  }
  if (status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  if (status === 403) {
    return "Chỉ Điều phối viên mới được gửi lại lệnh tiền bị lỗi."
  }
  if (status === 404) {
    return "Không tìm thấy hợp đồng tương ứng."
  }
  if (status === 409) {
    return "Trạng thái hợp đồng vừa thay đổi nên không thể gửi lại lệnh này. Danh sách đã được cập nhật."
  }
  if (status >= 500) {
    return "Hệ thống tạm thời chưa tiếp nhận được yêu cầu gửi lại. Vui lòng thử lại sau."
  }
  return "Chưa gửi lại được lệnh tiền. Vui lòng thử lại."
}
