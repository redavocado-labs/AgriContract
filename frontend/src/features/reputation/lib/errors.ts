import { parseApiError } from "@/shared/api/errors"

const reputationErrors: Record<string, string> = {
  SELF_DECISION_FORBIDDEN: "Bạn không thể duyệt đề xuất do chính mình tạo",
  PROPOSER_CANNOT_DECIDE: "Bạn không thể duyệt đề xuất do chính mình tạo",
  ACTION_ALREADY_PENDING: "Mục tiêu này đang có đề xuất chờ duyệt.",
  PENDING_ACTION_EXISTS: "Mục tiêu này đang có đề xuất chờ duyệt.",
  LOCK_NOT_ACTIVE: "Khoá uy tín này không còn hiệu lực.",
  PAIR_NOT_ELEVATED_RISK: "Cặp đối tác này không còn cờ rủi ro AML.",
  ACTION_NOT_PROPOSED: "Đề xuất này đã được xử lý trước đó. Đã tải lại danh sách.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu trùng khóa thao tác nhưng khác dữ liệu. Tải lại trước khi gửi lại.",
  VALIDATION_ERROR: "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra lại.",
}

export function reputationErrorMessage(
  error: unknown,
  context: "default" | "decision" = "default"
): string {
  const parsed = parseApiError(error)
  if (parsed.code && Object.hasOwn(reputationErrors, parsed.code)) {
    return reputationErrors[parsed.code] ?? "Thao tác uy tín không thành công."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403) {
    if (context === "decision") {
      return "Bạn không thể duyệt đề xuất do chính mình tạo"
    }
    return "Bạn không có quyền thực hiện thao tác quản trị uy tín này."
  }
  if (parsed.status === 404)
    return "Không tìm thấy khoá uy tín, cặp rủi ro hoặc đề xuất được yêu cầu."
  if (parsed.status === 409)
    return "Mục tiêu này đang có đề xuất chờ duyệt hoặc trạng thái đã thay đổi. Đang tải lại."
  if (parsed.status && parsed.status >= 500)
    return "Dịch vụ uy tín tạm thời gặp sự cố. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message || "Không thể xử lý yêu cầu uy tín."
}
