import { isPlannedMockActive } from "@/shared/api/planned-mock"

/**
 * What the running backend serves today for notifications.
 * Flip `inbox.enabled` to `true` when issue 897 (D147 in-app notifications) ships.
 */
export const notificationCapabilities = {
  /** GET /api/v1/notifications/mine + POST /api/v1/notifications/mine/read (issue 897). */
  inbox: {
    enabled: false,
    reason:
      "Hộp thông báo trong ứng dụng chưa được máy chủ hỗ trợ. Các thông báo quan trọng vẫn được gửi qua email.",
  },
} as const

export function isNotificationInboxEnabled(): boolean {
  return notificationCapabilities.inbox.enabled || isPlannedMockActive()
}
