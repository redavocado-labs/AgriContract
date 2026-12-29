import { parseApiError } from "@/shared/api/errors"

const level2Errors: Record<string, string> = {
  LEVEL2_ORG_EXISTS: "Tên tổ chức giám định cấp 2 này đã tồn tại trong danh sách.",
  LEVEL2_ORG_NOT_FOUND: "Không tìm thấy tổ chức giám định cấp 2 này.",
  LEVEL2_ORG_NOT_ALLOWED:
    "Tổ chức giám định cấp 2 không còn trong danh sách hoạt động.",
  LEVEL2_COMMISSION_NOT_FOUND:
    "Không tìm thấy hồ sơ yêu cầu giám định cấp 2 tương ứng.",
  EMAIL_NOTICE_NOT_FOUND: "Không tìm thấy email xác nhận tương ứng.",
  REPORT_NOT_FOUND: "Không tìm thấy báo cáo giám định cấp 2 này.",
  REPORT_STATE_CONFLICT: "Báo cáo hoặc hồ sơ đã thay đổi, tải lại",
  COMMISSION_STATE_CONFLICT: "Báo cáo hoặc hồ sơ đã thay đổi, tải lại",
  REPORT_NOT_OPENED: "Mở tệp báo cáo trước khi duyệt hoặc từ chối.",
  COMMISSION_MISMATCH:
    "Báo cáo đã tự khớp với hồ sơ khác; không thể gán hồ sơ này.",
  REPORT_FILE_NOT_UPLOADED:
    "Tệp báo cáo chưa được tải lên cho hồ sơ này hoặc chưa quét xong (READY).",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu trùng khóa thao tác nhưng khác dữ liệu. Tải lại trước khi gửi lại.",
  FILE_TOO_LARGE: "Tệp báo cáo vượt quá giới hạn 10 MiB.",
  VALIDATION_ERROR: "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra lại các trường.",
}

export function isLevel2ConflictError(error: unknown): boolean {
  const { status, code } = parseApiError(error)
  return (
    status === 409 &&
    (code === "REPORT_STATE_CONFLICT" || code === "COMMISSION_STATE_CONFLICT")
  )
}

export function level2ErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.code && Object.hasOwn(level2Errors, parsed.code)) {
    return level2Errors[parsed.code] ?? "Yêu cầu không thành công."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403)
    return "Bạn không có quyền thực hiện thao tác giám định cấp 2 này."
  if (parsed.status === 404)
    return "Không tìm thấy dữ liệu giám định cấp 2 được yêu cầu."
  if (parsed.status === 409)
    return "Dữ liệu giám định cấp 2 đã thay đổi. Vui lòng tải lại."
  if (parsed.status === 413) return "Tệp báo cáo vượt quá giới hạn 10 MiB."
  if (parsed.status === 503)
    return "Dịch vụ lưu trữ tệp tạm thời không khả dụng. Vui lòng thử lại."
  if (parsed.status && parsed.status >= 500)
    return "Dịch vụ giám định tạm thời gặp sự cố. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message || "Không thể xử lý yêu cầu giám định cấp 2."
}
