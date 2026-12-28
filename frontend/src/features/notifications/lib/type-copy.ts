export type NotificationTone =
  | "info"
  | "success"
  | "warning"
  | "danger"
  | "neutral"

export interface NotificationCopy {
  title: string
  description: string
  categoryLabel: string
  variant: NotificationTone
}

export const FALLBACK_NOTIFICATION_COPY: NotificationCopy = {
  title: "Cập nhật mới từ hệ thống",
  description:
    "Có thay đổi trạng thái liên quan đến giao dịch hoặc hồ sơ của bạn trên AgriContract.",
  categoryLabel: "Hệ thống",
  variant: "neutral",
}

const ORG_AUTH_EXPIRING_COPY: NotificationCopy = {
  title: "Uỷ quyền sắp hết hạn",
  description: "Gia hạn uỷ quyền để không gián đoạn việc ký.",
  categoryLabel: "Tổ chức",
  variant: "warning",
}

export const NOTIFICATION_TYPE_COPY: Record<string, NotificationCopy> = {
  CONTRACT_OFFER_RECEIVED: {
    title: "Có đề nghị hợp đồng mới",
    description: "Xem điều khoản để thương lượng hoặc ký.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  CONTRACT_TERMS_REVISED: {
    title: "Điều khoản hợp đồng đã thay đổi",
    description: "Đọc lại điều khoản mới trước khi ký.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  CONTRACT_SIGNATURE_RECORDED: {
    title: "Đối tác đã ký hợp đồng",
    description: "Hợp đồng đang chờ chữ ký còn lại.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  CONTRACT_ANCHOR: {
    title: "Hợp đồng đã đủ hai chữ ký",
    description: "Hệ thống đang khoá tiền cọc để kích hoạt hợp đồng.",
    categoryLabel: "Hợp đồng",
    variant: "success",
  },
  CONTRACT_ACTIVATED: {
    title: "Hợp đồng đã có hiệu lực",
    description:
      "Tiền cọc đã được khoá. Theo dõi lịch giao hàng trong hợp đồng.",
    categoryLabel: "Hợp đồng",
    variant: "success",
  },
  CONTRACT_ACTIVATION_FAILED: {
    title: "Hợp đồng chưa kích hoạt được",
    description: "Khoá tiền cọc không thành công. Mở hợp đồng để xem cách xử lý.",
    categoryLabel: "Hợp đồng",
    variant: "danger",
  },
  ACTIVATION_CANCEL_REQUESTED: {
    title: "Có yêu cầu huỷ hợp đồng chưa kích hoạt",
    description: "Mở hợp đồng để xem yêu cầu và phản hồi.",
    categoryLabel: "Hợp đồng",
    variant: "warning",
  },
  CONTRACT_FINAL_PDF: {
    title: "Bản hợp đồng cuối đã sẵn sàng",
    description: "Bản PDF đã được gửi tới email của bạn.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  OFFER_WITHDRAWN: {
    title: "Đề nghị hợp đồng không còn hiệu lực",
    description: "Đề nghị đã được rút hoặc đã hết hạn. Không phát sinh phạt.",
    categoryLabel: "Hợp đồng",
    variant: "neutral",
  },
  MUTUAL_TERMINATION_PROPOSED: {
    title: "Có đề nghị chấm dứt hợp đồng",
    description: "Xem đề nghị và phản hồi trước thời hạn.",
    categoryLabel: "Hợp đồng",
    variant: "warning",
  },
  MUTUAL_REPLACEMENT_PROPOSED: {
    title: "Có đề nghị thay thế hợp đồng",
    description: "Xem đề nghị và phản hồi trước thời hạn.",
    categoryLabel: "Hợp đồng",
    variant: "warning",
  },
  CONTRACT_MUTUAL_TERMINATION: {
    title: "Hợp đồng đã chấm dứt theo thoả thuận",
    description: "Hai bên đã đồng ý chấm dứt hợp đồng.",
    categoryLabel: "Hợp đồng",
    variant: "neutral",
  },
  CONTRACT_TERMINATED_FOR_BREACH: {
    title: "Hợp đồng đã chấm dứt do vi phạm",
    description: "Mở hợp đồng để xem căn cứ và kết quả xử lý.",
    categoryLabel: "Hợp đồng",
    variant: "danger",
  },
  CONTRACT_MUTUAL_REPLACEMENT: {
    title: "Hợp đồng đã được thay thế",
    description: "Hai bên đã ký hợp đồng mới thay cho hợp đồng này.",
    categoryLabel: "Hợp đồng",
    variant: "neutral",
  },
  CONTRACT_TERMINATED_FOR_FORCE_MAJEURE: {
    title: "Hợp đồng đã chấm dứt do bất khả kháng",
    description: "Mở hợp đồng để xem căn cứ và kết quả xử lý.",
    categoryLabel: "Hợp đồng",
    variant: "warning",
  },
  CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE: {
    title: "Hợp đồng đã kết thúc do không kích hoạt được",
    description: "Hợp đồng chưa từng có hiệu lực. Mở hợp đồng để xem chi tiết.",
    categoryLabel: "Hợp đồng",
    variant: "danger",
  },
  CONTRACT_COMPLETED: {
    title: "Hợp đồng đã hoàn tất",
    description: "Tất cả các đợt giao đã được xử lý xong.",
    categoryLabel: "Hợp đồng",
    variant: "success",
  },
  MILESTONE_FUNDING_REMINDER: {
    title: "Sắp đến hạn khoá tiền đợt giao",
    description: "Bên mua cần có đủ số dư trước thời hạn.",
    categoryLabel: "Giao hàng",
    variant: "warning",
  },
  MILESTONE_FUNDING_FAILED: {
    title: "Chưa khoá được tiền đợt giao",
    description: "Mở đợt giao để xem nguyên nhân và hạn khắc phục.",
    categoryLabel: "Giao hàng",
    variant: "danger",
  },
  MILESTONE_FUNDING_CURE_DEADLINE: {
    title: "Sắp hết hạn khắc phục khoá tiền",
    description: "Bên mua cần bổ sung số dư trước thời hạn.",
    categoryLabel: "Giao hàng",
    variant: "danger",
  },
  MILESTONE_WEIGHED: {
    title: "Bên bán đã cân hàng",
    description: "Bên mua đối chiếu khối lượng khi nhận hàng.",
    categoryLabel: "Giao hàng",
    variant: "info",
  },
  MILESTONE_BUYER_RECEIVE_REMINDER: {
    title: "Nhắc ghi nhận nhận hàng",
    description: "Bên mua cần ghi nhận khối lượng nhận trước thời hạn.",
    categoryLabel: "Giao hàng",
    variant: "warning",
  },
  MILESTONE_CONFIRMED: {
    title: "Đợt giao đã được xác nhận",
    description: "Mở đợt giao để xem kết quả thanh toán.",
    categoryLabel: "Giao hàng",
    variant: "success",
  },
  MILESTONE_ANCHOR: {
    title: "Bằng chứng đợt giao đã được lưu",
    description: "Bản ghi của đợt giao đã được gửi tới email của bạn.",
    categoryLabel: "Giao hàng",
    variant: "info",
  },
  MILESTONE_LEVEL2_OPTOUT_REQUESTED: {
    title: "Có yêu cầu về giám định độc lập",
    description: "Xem yêu cầu và phản hồi trước thời hạn.",
    categoryLabel: "Giao hàng",
    variant: "warning",
  },
  MILESTONE_PROVISIONAL_LEVEL2: {
    title: "Đợt giao đang chờ giám định độc lập",
    description: "Kết quả hiện tại là tạm thời cho tới khi có giám định.",
    categoryLabel: "Giao hàng",
    variant: "info",
  },
  MILESTONE_FLAGGED: {
    title: "Đợt giao có vấn đề được báo",
    description: "Bên bán cần phản hồi trước thời hạn.",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  MILESTONE_FORCE_MAJEURE: {
    title: "Có cập nhật về bất khả kháng",
    description: "Mở đợt giao để xem yêu cầu hoặc kết quả.",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  BREACH_NOTICE: {
    title: "Có thông báo vi phạm",
    description: "Mở hợp đồng để xem nội dung và thời hạn phản hồi.",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  REMEDY_FINALIZED: {
    title: "Đã có quyết định xử lý cuối cùng",
    description: "Mở hợp đồng để xem kết quả.",
    categoryLabel: "Tranh chấp",
    variant: "info",
  },
  MILESTONE_PENALTY: {
    title: "Đợt giao có khoản chế tài",
    description: "Mở đợt giao để xem căn cứ và số tiền.",
    categoryLabel: "Tranh chấp",
    variant: "danger",
  },
  LEVEL1_5_INSPECTOR_ASSIGNED: {
    title: "Đã phân công giám định viên",
    description: "Mở để xem đợt giao cần giám định.",
    categoryLabel: "Tranh chấp",
    variant: "info",
  },
  LEVEL1_5_INSPECTOR_CANCELLED: {
    title: "Phân công giám định đã huỷ",
    description: "Phân công này không còn hiệu lực.",
    categoryLabel: "Tranh chấp",
    variant: "neutral",
  },
  USER_KYC_RESULT: {
    title: "Đã có kết quả xét duyệt hồ sơ",
    description: "Mở hồ sơ để xem kết quả.",
    categoryLabel: "Hồ sơ",
    variant: "info",
  },
  PLOT_EVIDENCE_REQUESTED: {
    title: "Lô đất cần bổ sung bằng chứng",
    description: "Mở danh sách lô đất để xem yêu cầu.",
    categoryLabel: "Lô đất",
    variant: "warning",
  },
  CATEGORY_APPROVED: {
    title: "Danh mục đã được duyệt",
    description: "Bạn có thể dùng danh mục này khi tạo sản phẩm.",
    categoryLabel: "Danh mục",
    variant: "success",
  },
  CATEGORY_REJECTED: {
    title: "Danh mục không được duyệt",
    description: "Mở danh mục đã đề xuất để xem lý do.",
    categoryLabel: "Danh mục",
    variant: "warning",
  },
  LISTING_MODERATION: {
    title: "Trạng thái hiển thị tin bán đã thay đổi",
    description: "Tin bán vừa bị tạm ẩn hoặc được hiển thị lại.",
    categoryLabel: "Tin bán",
    variant: "warning",
  },
  ORGANIZATION_INVITATION: {
    title: "Bạn có lời mời vào tổ chức",
    description: "Mở trang tổ chức để xem lời mời.",
    categoryLabel: "Tổ chức",
    variant: "info",
  },
  ORGANIZATION_AUTHORITY_GRANTED: {
    title: "Bạn được cấp quyền trong tổ chức",
    description: "Mở trang tổ chức để xem quyền của bạn.",
    categoryLabel: "Tổ chức",
    variant: "success",
  },
  ORGANIZATION_AUTHORIZATION_EXPIRING_7_DAYS: ORG_AUTH_EXPIRING_COPY,
  ORGANIZATION_AUTHORIZATION_EXPIRING_2_DAYS: ORG_AUTH_EXPIRING_COPY,
  ORGANIZATION_AUTHORIZATION_EXPIRED: {
    title: "Uỷ quyền đã hết hạn",
    description: "Cần uỷ quyền mới để tiếp tục ký hợp đồng.",
    categoryLabel: "Tổ chức",
    variant: "danger",
  },
  ORGANIZATION_CONTRACT_SIGNED_ON_BEHALF: {
    title: "Hợp đồng được ký thay mặt tổ chức",
    description: "Mở hợp đồng để kiểm tra.",
    categoryLabel: "Tổ chức",
    variant: "info",
  },
  ORGANIZATION_NO_SIGNER_LEFT: {
    title: "Tổ chức không còn người ký",
    description: "Cần cấp quyền ký cho một thành viên.",
    categoryLabel: "Tổ chức",
    variant: "danger",
  },
  ORGANIZATION_MEMBER_REMOVED: {
    title: "Thành viên đã rời tổ chức",
    description: "Mở trang tổ chức để xem danh sách hiện tại.",
    categoryLabel: "Tổ chức",
    variant: "neutral",
  },
}
