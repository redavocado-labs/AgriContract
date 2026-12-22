import { parseApiError } from "@/shared/api/errors"
import type { ConversationKind, SystemEventType } from "../api/conversations"

export function conversationKindLabel(kind: ConversationKind): string {
  return kind === "RFQ" ? "Từ yêu cầu báo giá" : "Trao đổi về hợp đồng"
}

export function systemEventLabel(event: SystemEventType): string {
  switch (event) {
    case "RFQ_UPDATED":
      return "Bên mua đã cập nhật yêu cầu báo giá"
    case "OFFER_SENT":
      return "Đã gửi đề nghị hợp đồng mới"
    case "CONTRACT_SIGNED":
      return "Hai bên đã ký hợp đồng"
    case "CONTRACT_ACTIVATED":
      return "Hợp đồng đã kích hoạt (đã khoá cọc)"
    case "OFFER_WITHDRAWN":
      return "Đề nghị hợp đồng đã được rút"
    case "CONTRACT_TERMINATED":
      return "Hợp đồng đã chấm dứt"
    case "CONTRACT_SETTLED":
      return "Hợp đồng đã hoàn tất"
    case "TERMS_CHANGED":
      return "Điều khoản hợp đồng vừa được chỉnh sửa"
    default:
      return "Thông báo hệ thống"
  }
}

const CONVERSATION_ERROR_MESSAGES: Record<string, string> = {
  CONVERSATION_NOT_FOUND: "Không tìm thấy cuộc trao đổi này.",
  CONVERSATION_READ_ONLY:
    "Cuộc trao đổi đã chuyển sang chế độ chỉ đọc nên không thể gửi thêm tin nhắn.",
  ROLE_FORBIDDEN: "Tài khoản của bạn không có quyền thực hiện thao tác này.",
  NOT_ORGANIZATION_MEMBER:
    "Bạn không thuộc tổ chức tham gia cuộc trao đổi này.",
  MEMBER_SUSPENDED:
    "Tài khoản thành viên của bạn đang tạm đình chỉ nên không thể nhắn tin.",
  TRADE_PERMISSION_REQUIRED:
    "Bạn cần có quyền giao dịch của tổ chức để gửi tin nhắn.",
  ORGANIZATION_NOT_VERIFIED:
    "Tổ chức của bạn chưa được xác minh nên chưa thể trao đổi.",
  ORGANIZATION_LOCKED:
    "Tổ chức hiện đang bị khoá giao dịch nên không thể gửi tin nhắn.",
  LISTING_NOT_OWNED:
    "Chỉ tổ chức bên bán mới được đính kèm nguồn hàng thuộc sở hữu của mình.",
  OWN_LISTING: "Không thể tự mở cuộc trao đổi với nguồn hàng của chính tổ chức bạn.",
  NOT_RFQ_OWNER:
    "Bạn không phải chủ sở hữu yêu cầu báo giá này nên không thể mở trao đổi.",
  RFQ_NOT_OPEN: "Yêu cầu báo giá không còn mở để tạo cuộc trao đổi mới.",
  DEPENDENCY_UNAVAILABLE:
    "Dịch vụ liên quan đang tạm gián đoạn. Vui lòng thử lại sau ít phút.",
  VALIDATION_ERROR: "Nội dung tin nhắn chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_FAILED: "Nội dung tin nhắn chưa hợp lệ. Vui lòng kiểm tra lại.",
  UNAUTHORIZED: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  FORBIDDEN: "Bạn không có quyền thực hiện thao tác này.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu vừa xung đột với thao tác trước. Vui lòng tải lại cuộc trao đổi.",
}

/** Rule C-06: map backend conversation error codes to Vietnamese copy. */
export function conversationError(error: unknown): string {
  const { status, code } = parseApiError(error)
  if (code && CONVERSATION_ERROR_MESSAGES[code]) {
    return CONVERSATION_ERROR_MESSAGES[code]
  }
  if (status === 401) return CONVERSATION_ERROR_MESSAGES.UNAUTHORIZED!
  if (status === 403) return CONVERSATION_ERROR_MESSAGES.FORBIDDEN!
  if (status === 404) return CONVERSATION_ERROR_MESSAGES.CONVERSATION_NOT_FOUND!
  if (status === 409) {
    return "Trạng thái cuộc trao đổi vừa thay đổi. Vui lòng tải lại trước khi thử lại."
  }
  if (status === 400 || status === 422) {
    return CONVERSATION_ERROR_MESSAGES.VALIDATION_ERROR!
  }
  if (status >= 500) {
    return "Dịch vụ trao đổi đang gặp sự cố. Vui lòng thử lại sau."
  }
  return "Không thể xử lý thao tác trao đổi lúc này. Vui lòng kiểm tra kết nối và thử lại."
}
