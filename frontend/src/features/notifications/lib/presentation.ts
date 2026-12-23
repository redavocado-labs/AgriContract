import { parseApiError } from "@/shared/api/errors"
import type { AppRole } from "@/shared/auth/auth-store"
import type {
  NotificationChannelKey,
  NotificationItem,
} from "../api/notifications"
import {
  FALLBACK_NOTIFICATION_COPY,
  NOTIFICATION_TYPE_COPY,
  type NotificationCopy,
} from "./type-copy"

export type { NotificationCopy, NotificationTone } from "./type-copy"

export interface NotificationTarget {
  href: string
  label: string
}

export function notificationCopy(type: string): NotificationCopy {
  return NOTIFICATION_TYPE_COPY[type] ?? FALLBACK_NOTIFICATION_COPY
}

export function notificationTarget(
  item: Pick<NotificationItem, "type" | "contractId" | "milestoneId">,
  viewerRoles: readonly AppRole[] = []
): NotificationTarget | null {
  if (item.contractId) {
    if (viewerRoles.includes("INSPECTOR")) {
      return {
        href: "/inspections",
        label: "Xem giám định",
      }
    }
    if (item.milestoneId) {
      return {
        href: `/contracts/${encodeURIComponent(item.contractId)}/milestones/${encodeURIComponent(item.milestoneId)}`,
        label: "Xem đợt giao",
      }
    }
    return {
      href: `/contracts/${encodeURIComponent(item.contractId)}`,
      label: "Xem hợp đồng",
    }
  }

  if (item.type === "USER_KYC_RESULT") {
    return { href: "/account", label: "Xem hồ sơ" }
  }
  if (item.type === "PLOT_EVIDENCE_REQUESTED") {
    return { href: "/seller/plots", label: "Xem lô đất" }
  }
  if (
    item.type.startsWith("CATEGORY_") ||
    item.type === "LISTING_MODERATION"
  ) {
    return { href: "/seller/listings", label: "Xem tin bán" }
  }
  if (item.type.startsWith("ORGANIZATION_")) {
    return { href: "/workspace/organization", label: "Xem tổ chức" }
  }
  return null
}

export function notificationTargetHref(
  item: Pick<NotificationItem, "type" | "contractId" | "milestoneId">,
  viewerRoles: readonly AppRole[] = []
): string | null {
  return notificationTarget(item, viewerRoles)?.href ?? null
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

const ERROR_BY_CODE: Record<string, string> = {
  VALIDATION_FAILED: "Dữ liệu thông báo chưa hợp lệ. Vui lòng thử lại.",
  VALIDATION_ERROR: "Dữ liệu thông báo chưa hợp lệ. Vui lòng thử lại.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu vừa được xử lý trước đó. Vui lòng tải lại trang.",
  NETWORK_ERROR:
    "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.",
}

export function notificationErrorMessage(failure: unknown): string {
  const { code, status } = parseApiError(failure)
  if (ERROR_BY_CODE[code]) {
    return ERROR_BY_CODE[code]
  }
  if (status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  if (status === 403) {
    return "Tài khoản hiện tại không có quyền cập nhật tuỳ chọn thông báo này."
  }
  if (status === 409) {
    return "Thông tin vừa thay đổi, đã cập nhật."
  }
  if (status >= 500) {
    return "Dịch vụ thông báo đang tạm gián đoạn. Vui lòng thử lại sau."
  }
  return "Không thể cập nhật thông báo lúc này. Vui lòng thử lại."
}
