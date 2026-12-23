import type { AppRole } from "@/shared/auth/auth-store"
import type { NotificationItem } from "../api/notifications"
import { notificationTarget } from "./presentation"

export interface NotificationAvailableActions {
  canMarkRead: boolean
  canOpenTarget: boolean
}

export function getNotificationAvailableActions(
  item: Pick<NotificationItem, "type" | "readAt" | "contractId" | "milestoneId">,
  authenticated: boolean,
  viewerRoles: readonly AppRole[] = []
): NotificationAvailableActions {
  return {
    canMarkRead: authenticated && item.readAt === null,
    canOpenTarget: notificationTarget(item, viewerRoles) !== null,
  }
}
