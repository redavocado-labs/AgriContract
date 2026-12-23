import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { isNotificationInboxEnabled } from "../api/capabilities"
import {
  getMyNotificationPreferences,
  listMyNotifications,
  markMyNotificationsRead,
  updateMyNotificationPreferences,
  type NotificationPreferences,
} from "../api/notifications"
import { notificationKeys } from "./notification-keys"
import { useNotificationSocketOpen } from "./use-notification-socket"

export { notificationKeys }

export function useMyNotifications(params?: {
  unread?: boolean
  page?: number
  size?: number
}) {
  const authenticated = useAuthStore((state) => state.authenticated)
  const inboxEnabled = isNotificationInboxEnabled()
  const page = params?.page ?? 0
  const size = params?.size ?? 20
  return useQuery({
    queryKey: notificationKeys.list(params?.unread, page, size),
    queryFn: ({ signal }) =>
      listMyNotifications({ unread: params?.unread, page, size }, signal),
    enabled: authenticated && inboxEnabled,
  })
}

export function useUnreadNotificationCount() {
  const authenticated = useAuthStore((state) => state.authenticated)
  const inboxEnabled = isNotificationInboxEnabled()
  const socketOpen = useNotificationSocketOpen()
  return useQuery({
    queryKey: notificationKeys.unreadCount,
    queryFn: async ({ signal }) => {
      const page = await listMyNotifications(
        { unread: true, page: 0, size: 1 },
        signal
      )
      return page.unreadCount
    },
    enabled: authenticated && inboxEnabled,
    staleTime: 30_000,
    refetchOnWindowFocus: true,
    refetchInterval: socketOpen ? false : 60_000,
    refetchIntervalInBackground: false,
    retry: false,
  })
}

export interface MarkNotificationsReadInput {
  notificationIds?: string[]
  idempotencyKey?: string
}

export function useMarkNotificationsRead() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input?: string[] | MarkNotificationsReadInput) => {
      if (Array.isArray(input) || input === undefined) {
        return markMyNotificationsRead(input)
      }
      return markMyNotificationsRead(
        input.notificationIds,
        input.idempotencyKey
      )
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: notificationKeys.lists })
      void qc.invalidateQueries({ queryKey: notificationKeys.unreadCount })
    },
  })
}

export function useNotificationPreferences() {
  const authenticated = useAuthStore((state) => state.authenticated)
  return useQuery({
    queryKey: notificationKeys.preferences,
    queryFn: ({ signal }) => getMyNotificationPreferences(signal),
    enabled: authenticated,
  })
}

export interface UpdateNotificationPreferencesInput {
  body: NotificationPreferences
  idempotencyKey?: string
}

export function useUpdateNotificationPreferences() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (
      input: NotificationPreferences | UpdateNotificationPreferencesInput
    ) => {
      if ("body" in input) {
        return updateMyNotificationPreferences(
          input.body,
          input.idempotencyKey
        )
      }
      return updateMyNotificationPreferences(input)
    },
    onSuccess: (next) => {
      qc.setQueryData(notificationKeys.preferences, next)
    },
  })
}
