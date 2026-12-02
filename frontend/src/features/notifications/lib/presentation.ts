import { parseApiError } from "@/shared/api/errors"
import type {
  NotificationChannelKey,
  NotificationItem,
} from "../api/notifications"

export interface NotificationCopy {
  title: string
  description: string
  categoryLabel: string
  variant: "info" | "success" | "warning" | "danger" | "neutral"
}

const TYPE_COPY: Record<string, NotificationCopy> = {
  CONTRACT_OFFERED: {
    title: "Có đề nghị hợp đồng mới",
    description:
      "Đối tác vừa gửi đề nghị hợp đồng cà phê. Hãy xem điều khoản để thương lượng hoặc ký xác nhận.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  CONTRACT_TERMS_REVISED: {
    title: "Điều khoản hợp đồng đã được cập nhật",
    description:
      "Đối tác vừa điều chỉnh điều khoản đề nghị và tạo mã vân tay mới. Kiểm tra lại trước khi ký.",
    categoryLabel: "Hợp đồng",
    variant: "info",
  },
  CONTRACT_SIGNED: {
    title: "Hợp đồng đã được ký kết",
    description:
      "Hai bên đã ký trên cùng một mã vân tay điều khoản. Hệ thống đang tiến hành khoá cọc để kích hoạt.",
    categoryLabel: "Hợp đồng",
    variant: "success",
  },
  CONTRACT_ACTIVATED: {
    title: "Hợp đồng đã có hiệu lực",
    description:
      "Tiền cọc đã được khoá thành công trên tài khoản ký quỹ. Hợp đồng bắt đầu theo lịch giao hàng.",
    categoryLabel: "Ký quỹ",
    variant: "success",
  },
  MUTUAL_TERMINATION_PROPOSED: {
    title: "Đối tác đề nghị chấm dứt hợp đồng theo thoả thuận",
    description:
      "Đề nghị có hiệu lực 3 ngày làm việc. Bạn có thể xem chi tiết và xác nhận trong mục Chấm dứt & thay thế.",
    categoryLabel: "Hợp đồng",
    variant: "warning",
  },
  MILESTONE_FUNDED: {
    title: "Tiền đợt giao hàng đã được khoá",
    description:
      "Bên mua đã khoá đủ tiền cho đợt giao hàng. Bên bán có thể chuẩn bị xuất hàng và khai báo khối lượng cân.",
    categoryLabel: "Ký quỹ",
    variant: "success",
  },
  MILESTONE_FUNDING_FAILED: {
    title: "Khoá tiền đợt giao hàng chưa thành công",
    description:
      "Tài khoản bên mua chưa đủ số dư hoặc lệnh khoá tiền gặp sự cố. Cần bổ sung tiền trong cửa sổ khắc phục.",
    categoryLabel: "Ký quỹ",
    variant: "danger",
  },
  MILESTONE_SELLER_WEIGHED: {
    title: "Bên bán đã khai báo khối lượng xuất hàng",
    description:
      "Phiếu cân và ảnh thực địa của đợt hàng đã được gửi lên. Bên mua đối chiếu và ghi nhận khối lượng khi nhận hàng.",
    categoryLabel: "Giao hàng",
    variant: "info",
  },
  MILESTONE_BUYER_RECEIVED: {
    title: "Bên mua đã ghi nhận nhận hàng",
    description:
      "Đợt hàng đang trong cửa sổ xác nhận chất lượng và khối lượng trước khi tự động giải ngân.",
    categoryLabel: "Giao hàng",
    variant: "info",
  },
  MILESTONE_SETTLED: {
    title: "Đợt giao hàng đã tất toán và giải ngân",
    description:
      "Tiền hàng đã được chuyển cho bên bán và phần dư (nếu có) đã hoàn về bên mua.",
    categoryLabel: "Ký quỹ",
    variant: "success",
  },
  MILESTONE_FLAGGED: {
    title: "Bên mua báo vấn đề trên đợt giao hàng",
    description:
      "Bên bán cần phản hồi trong thời hạn quy định (chấp nhận hoặc yêu cầu giám định độc lập).",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  DISPUTE_DECIDED: {
    title: "Đã có quyết định xử lý tranh chấp",
    description:
      "Quyết định quy lỗi đã được ban hành. Xem chi tiết căn cứ và thời hạn cửa sổ phản đối 2 ngày làm việc (nếu áp dụng).",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  FORCE_MAJEURE_CLAIMED: {
    title: "Có yêu cầu bất khả kháng trên đợt giao hàng",
    description:
      "Hồ sơ bất khả kháng đã được gửi tới Trọng tài viên xem xét; hạn giao hàng của đợt đang tạm dừng.",
    categoryLabel: "Tranh chấp",
    variant: "warning",
  },
  KYC_APPROVED: {
    title: "Hồ sơ tổ chức đã được xác minh",
    description:
      "Tổ chức của bạn đã đủ điều kiện tham gia giao dịch, đăng tin và ký hợp đồng trên nền tảng.",
    categoryLabel: "Hồ sơ",
    variant: "success",
  },
}

export function notificationCopy(type: string): NotificationCopy {
  return (
    TYPE_COPY[type] ?? {
      title: "Cập nhật mới từ hệ thống",
      description:
        "Có thay đổi trạng thái liên quan đến giao dịch hoặc hồ sơ của bạn trên AgriContract.",
      categoryLabel: "Hệ thống",
      variant: "neutral",
    }
  )
}

export function notificationTargetHref(
  item: Pick<NotificationItem, "contractId" | "milestoneId">
): string | null {
  if (!item.contractId) return null
  if (item.milestoneId) {
    return `/contracts/${encodeURIComponent(item.contractId)}/milestones/${encodeURIComponent(item.milestoneId)}`
  }
  return `/contracts/${encodeURIComponent(item.contractId)}`
}

export const NOTIFICATION_CHANNEL_META: Record<
  NotificationChannelKey,
  { label: string; description: string }
> = {
  contract: {
    label: "Hợp đồng",
    description:
      "Đề nghị mới, chỉnh sửa điều khoản, ký kết, kích hoạt và chấm dứt/thay thế.",
  },
  delivery: {
    label: "Giao hàng từng đợt",
    description:
      "Khai báo khối lượng cân, ghi nhận nhận hàng và nhắc hạn giao nhận.",
  },
  dispute: {
    label: "Tranh chấp & bất khả kháng",
    description:
      "Báo vấn đề đợt hàng, phân công giám định, phán quyết và cửa sổ phản đối.",
  },
  money: {
    label: "Ký quỹ & giải ngân",
    description:
      "Khoá tiền cọc, khoá tiền đợt hàng, giải ngân và hoàn trả số dư.",
  },
}

export function notificationErrorMessage(failure: unknown): string {
  const { status } = parseApiError(failure)
  if (status === 403) {
    return "Tài khoản hiện tại không có quyền cập nhật tuỳ chọn thông báo này."
  }
  return "Không thể cập nhật thông báo lúc này. Vui lòng thử lại."
}
