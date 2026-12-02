import type { ConversationOrigin, SystemEventType } from "../api/conversations"

export function conversationOriginLabel(origin: ConversationOrigin): string {
  return origin === "RFQ" ? "Từ yêu cầu báo giá" : "Từ đề nghị hợp đồng"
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
