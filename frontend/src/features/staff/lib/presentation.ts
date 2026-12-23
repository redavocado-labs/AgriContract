import { parseApiError } from "@/shared/api/errors"
import { ROLE_LABELS, type AppRole } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { AccountRole, StaffAccount } from "../api/staff"

export const STAFF_ROLE_LABELS: Record<AccountRole, string> = ROLE_LABELS

export function staffRoleLabel(role: AccountRole | AppRole): string {
  return STAFF_ROLE_LABELS[role] ?? "Nhân viên"
}

/**
 * Reuses the KYC verify form's Vietnam end-of-day conversion (+07:00 -> UTC ISO).
 */
export function parseLicenceExpiryDate(
  dateString: string,
  nowMs = Date.now()
): { value: string } | { error: string } {
  const trimmed = dateString.trim()
  if (!trimmed) {
    return {
      error:
        "Vui lòng chọn ngày hết hạn giấy phép hoặc chọn Giấy phép không có thời hạn.",
    }
  }
  const parsed = new Date(`${trimmed}T23:59:59+07:00`)
  if (Number.isNaN(parsed.getTime()) || parsed.getTime() <= nowMs) {
    return { error: "Ngày hết hạn giấy phép phải nằm ở tương lai." }
  }
  return { value: parsed.toISOString() }
}

export function formatStaffAccountState(account: StaffAccount): string {
  if (account.enabled) {
    return "Đang hoạt động"
  }
  if (account.lockedAt) {
    return `Đã khoá lúc ${vietnamTime(account.lockedAt)}`
  }
  return "Đã khoá"
}

export function formatInspectorLicenceValue(
  authorizationExpiresAt: string | null
): string {
  if (!authorizationExpiresAt) {
    return "Không có thời hạn"
  }
  return vietnamTime(authorizationExpiresAt)
}

const ERROR_BY_CODE: Record<string, string> = {
  SELF_STAFF_LOCK: "Bạn không thể tự khoá tài khoản của mình.",
  LAST_ADMIN_PROTECTED:
    "Đây là quản trị viên đang hoạt động cuối cùng nên không khoá được.",
  USER_ALREADY_EXISTS: "Email này đã có tài khoản.",
  EMAIL_ALREADY_CLAIMED: "Email này đã có tài khoản.",
  STAFF_ACCOUNT_LOCKED: "Tài khoản này đang bị khoá.",
  STAFF_ROLE_NOT_AVAILABLE: "Không tạo được tài khoản với vai trò này.",
  NOT_AN_INSPECTOR: "Tài khoản này không phải giám định viên.",
  IDENTITY_PROVIDER_UNAVAILABLE:
    "Dịch vụ đăng nhập đang gián đoạn. Vui lòng thử lại sau.",
  USER_NOT_FOUND: "Không tìm thấy tài khoản nhân viên.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu này vừa được xử lý trước đó. Vui lòng kiểm tra lại danh sách.",
  VALIDATION_FAILED: "Thông tin nhập chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_ERROR: "Thông tin nhập chưa hợp lệ. Vui lòng kiểm tra lại.",
  NETWORK_ERROR:
    "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.",
}

export function staffErrorMessage(failure: unknown): string {
  const { code, status } = parseApiError(failure)
  if (Object.hasOwn(ERROR_BY_CODE, code)) {
    return ERROR_BY_CODE[code] ?? "Yêu cầu không thành công. Vui lòng thử lại."
  }
  if (status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  if (status === 403) {
    return "Bạn không có quyền thực hiện thao tác này."
  }
  if (status === 404) {
    return "Không tìm thấy tài khoản nhân viên."
  }
  if (status === 409) {
    return "Thông tin vừa thay đổi, đã cập nhật."
  }
  if (status >= 500) {
    return "Dịch vụ tài khoản đang tạm gián đoạn. Vui lòng thử lại sau."
  }
  return "Không thể thực hiện yêu cầu lúc này. Vui lòng thử lại."
}
