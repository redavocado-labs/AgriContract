import { parseApiError } from "@/shared/api/errors"
import type {
  DeadLetterActionKind,
  DeadLetterStatus,
} from "../types/dead-letter"

export function deadLetterStatusMeta(status: DeadLetterStatus): {
  label: string
  variant: "warning" | "info" | "success" | "neutral"
} {
  switch (status) {
    case "OPEN":
      return { label: "Đang mở", variant: "warning" }
    case "PROPOSED":
      return { label: "Chờ duyệt", variant: "info" }
    case "REPLAYED":
      return { label: "Đã gửi lại", variant: "success" }
    case "PARKED":
      return { label: "Đã cất đi", variant: "neutral" }
  }
}

export function deadLetterEventTypeLabel(eventType: string | null): string {
  const trimmed = eventType?.trim()
  return trimmed ? trimmed : "Không đọc được"
}

export interface DeadLetterActionSuccessNotice {
  title: string
  description?: string
}

/**
 * Feedback follows the `status` returned by the server, never the button clicked.
 */
export function deadLetterActionSuccessNotice(
  status: DeadLetterStatus
): DeadLetterActionSuccessNotice {
  switch (status) {
    case "REPLAYED":
      return {
        title: "Đã gửi lại",
        description:
          "Thông điệp đã được đưa lại vào hàng đợi để dịch vụ xử lý.",
      }
    case "PROPOSED":
      return {
        title: "Đã gửi đề xuất, chờ ADMIN duyệt",
      }
    case "PARKED":
      return {
        title: "Đã cất đi",
      }
    case "OPEN":
      return {
        title: "Đã từ chối",
      }
  }
}

export interface DeadLetterMutationErrorResult {
  message: string
  shouldRefetch: boolean
}

export function mapDeadLetterMutationError(
  error: unknown
): DeadLetterMutationErrorResult {
  const parsed = parseApiError(error)

  if (parsed.status === 409) {
    if (parsed.code === "SAME_ACTOR") {
      return {
        message: "Người đề xuất không được tự duyệt đề xuất của mình.",
        shouldRefetch: false,
      }
    }
    if (parsed.code === "DEAD_LETTER_STATE_CONFLICT") {
      return {
        message:
          "Thông điệp này vừa được người khác xử lý. Danh sách đã được tải lại.",
        shouldRefetch: true,
      }
    }
    return {
      message:
        "Thông điệp này vừa được người khác xử lý. Danh sách đã được tải lại.",
      shouldRefetch: true,
    }
  }

  if (parsed.status === 503 || parsed.code === "SERVICE_UNAVAILABLE") {
    return {
      message: "Chưa gửi được, chưa có gì thay đổi. Hãy thử lại.",
      shouldRefetch: false,
    }
  }

  // No answer: the server may have done it. Retrying in the same dialog reuses the Idempotency-Key.
  if (parsed.status === 0 || parsed.code === "NETWORK_ERROR") {
    return {
      message:
        "Mất kết nối, chưa rõ thao tác đã được ghi nhận chưa. Hãy thử lại.",
      shouldRefetch: false,
    }
  }

  if (parsed.status === 404) {
    return {
      message: "Không tìm thấy thông điệp này.",
      shouldRefetch: true,
    }
  }

  if (parsed.status === 400) {
    return {
      message: "Lý do không hợp lệ (cần từ 10 đến 500 ký tự). Vui lòng kiểm tra lại.",
      shouldRefetch: false,
    }
  }

  if (parsed.status === 403) {
    return {
      message: "Tài khoản hiện tại không có quyền thực hiện thao tác này.",
      shouldRefetch: false,
    }
  }

  return {
    message: "Không thực hiện được thao tác. Vui lòng thử lại.",
    shouldRefetch: false,
  }
}

export function isDeadLetterListUnsupportedError(error: unknown): boolean {
  return parseApiError(error).status === 404
}

export interface DeadLetterDialogCopy {
  title: string
  bannerVariant: "info" | "warning"
  bannerText: string
  confirmLabel: string
  pendingLabel: string
  confirmVariant: "default" | "destructive-solid"
}

export function deadLetterDialogCopy(
  action: DeadLetterActionKind,
  approvalRequired: boolean
): DeadLetterDialogCopy {
  if (action === "replay") {
    if (approvalRequired) {
      return {
        title: "Đề xuất gửi lại thông điệp",
        bannerVariant: "warning",
        bannerText:
          "Hàng đợi này cần kiểm soát hai người. Thông điệp chưa được gửi ngay mà chuyển sang trạng thái chờ ADMIN duyệt.",
        confirmLabel: "Gửi đề xuất",
        pendingLabel: "Đang gửi đề xuất…",
        confirmVariant: "default",
      }
    }
    return {
      title: "Xác nhận gửi lại thông điệp",
      bannerVariant: "info",
      bannerText:
        "Thông điệp sẽ được đưa lại vào hàng đợi để dịch vụ xử lý. Thao tác này chỉ đưa vào hàng đợi, không đảm bảo đã xử lý xong ngay.",
      confirmLabel: "Gửi lại",
      pendingLabel: "Đang gửi lại…",
      confirmVariant: "default",
    }
  }

  if (action === "park") {
    return {
      title: "Xác nhận cất thông điệp",
      bannerVariant: "warning",
      bannerText:
        "Thông điệp sẽ được cất đi (không xử lý nữa nhưng vẫn giữ lại để tra cứu). Sau này vẫn có thể gửi lại nếu thông điệp đọc được.",
      confirmLabel: "Cất đi",
      pendingLabel: "Đang lưu…",
      confirmVariant: "default",
    }
  }

  if (action === "approve") {
    return {
      title: "Duyệt gửi lại thông điệp",
      bannerVariant: "info",
      bannerText:
        "Sau khi duyệt, thông điệp sẽ được đưa lại vào hàng đợi để dịch vụ xử lý. Thao tác này chỉ đưa vào hàng đợi, không đảm bảo đã xử lý xong ngay.",
      confirmLabel: "Duyệt gửi lại",
      pendingLabel: "Đang duyệt…",
      confirmVariant: "default",
    }
  }

  return {
    title: "Từ chối đề xuất gửi lại",
    bannerVariant: "warning",
    bannerText:
      "Đề xuất gửi lại sẽ bị từ chối và thông điệp quay về trạng thái Đang mở để Điều phối viên xử lý lại.",
    confirmLabel: "Từ chối đề xuất",
    pendingLabel: "Đang gửi…",
    confirmVariant: "destructive-solid",
  }
}
