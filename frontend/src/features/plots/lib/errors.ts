import { parseApiError } from "@/shared/api/errors"

export function plotReviewError(error: unknown) {
  const { status, code } = parseApiError(error)
  if (code === "PLOT_REVIEW_CLOSED") return "Hồ sơ này đã được kết luận, không nhận thêm quyết định."
  if (code === "IDEMPOTENCY_KEY_REUSED") return "Yêu cầu trùng với một quyết định khác. Vui lòng gửi lại."
  if (code === "PLOT_REVIEW_NOT_FOUND" || status === 404) return "Không tìm thấy hồ sơ review."
  if (status === 403) return "Chỉ tài khoản Bộ phận vận hành mới xử lý được hồ sơ này."
  if (status === 503) return "Chưa lấy được email của bên bán. Vui lòng thử lại sau."
  return "Chưa gửi được quyết định. Vui lòng thử lại."
}
