/**
 * What the running backend serves today for notifications.
 * In-app notifications and WebSocket push shipped in issues 897 and 906 (D147, D160).
 */
export const notificationCapabilities = {
  /** GET /api/v1/notifications/mine + POST /api/v1/notifications/mine/read. */
  inbox: {
    enabled: true,
  },
} as const

export function isNotificationInboxEnabled(): boolean {
  return notificationCapabilities.inbox.enabled
}
