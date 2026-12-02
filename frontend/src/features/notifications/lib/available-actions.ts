import type { NotificationItem } from "../api/notifications"

export interface NotificationAvailableActions {
  canMarkRead: boolean
  canOpenTarget: boolean
}

export function getNotificationAvailableActions(
  item: Pick<NotificationItem, "readAt" | "contractId">,
  authenticated: boolean
): NotificationAvailableActions {
  return {
    canMarkRead: authenticated && item.readAt === null,
    canOpenTarget: Boolean(item.contractId),
  }
}
