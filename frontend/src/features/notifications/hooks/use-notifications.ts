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

export const notificationKeys = {
  all: ["notifications"] as const,
  list: (unread: boolean | undefined, page: number, size: number) =>
    ["notifications", "list", unread ?? "ALL", page, size] as const,
  unreadCount: ["notifications", "unread-count"] as const,
  preferences: ["notifications", "preferences"] as const,
}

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
    refetchInterval: 60_000,
    refetchIntervalInBackground: false,
    retry: false,
  })
}

export function useMarkNotificationsRead() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (notificationIds?: string[]) =>
      markMyNotificationsRead(notificationIds),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: notificationKeys.all })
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

export function useUpdateNotificationPreferences() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (body: NotificationPreferences) =>
      updateMyNotificationPreferences(body),
    onSuccess: (next) => {
      qc.setQueryData(notificationKeys.preferences, next)
    },
  })
}
