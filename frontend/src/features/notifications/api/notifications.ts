import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const notificationItemSchema = z.object({
  notificationId: z.string().uuid(),
  type: z.string().min(1),
  contractId: z.string().uuid().nullable(),
  milestoneId: z.string().uuid().nullable(),
  createdAt: z.string(),
  readAt: z.string().nullable(),
})
export type NotificationItem = z.infer<typeof notificationItemSchema>

export const notificationPageSchema = z.object({
  unreadCount: z.number().int().nonnegative(),
  content: z.array(notificationItemSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type NotificationPage = z.infer<typeof notificationPageSchema>

export const notificationPreferencesSchema = z.object({
  email: z.object({
    contract: z.boolean(),
    delivery: z.boolean(),
    dispute: z.boolean(),
    money: z.boolean(),
  }),
})
export type NotificationPreferences = z.infer<
  typeof notificationPreferencesSchema
>
export type NotificationChannelKey = keyof NotificationPreferences["email"]

export async function listMyNotifications(
  params?: { unread?: boolean; page?: number; size?: number },
  signal?: AbortSignal
): Promise<NotificationPage> {
  const response = await apiClient.get("/api/v1/notifications/mine", {
    params: {
      ...(params?.unread !== undefined ? { unread: params.unread } : {}),
      page: params?.page ?? 0,
      size: params?.size ?? 20,
    },
    signal,
  })
  return notificationPageSchema.parse(response.data)
}

export async function markMyNotificationsRead(
  notificationIds?: string[],
  idempotencyKey: string = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    "/api/v1/notifications/mine/read",
    notificationIds && notificationIds.length > 0 ? { notificationIds } : {},
    {
      headers: { "Idempotency-Key": idempotencyKey },
    }
  )
}

export async function getMyNotificationPreferences(
  signal?: AbortSignal
): Promise<NotificationPreferences> {
  const response = await apiClient.get("/api/v1/notifications/preferences", {
    signal,
  })
  return notificationPreferencesSchema.parse(response.data)
}

export async function updateMyNotificationPreferences(
  body: NotificationPreferences,
  idempotencyKey: string = newIdempotencyKey()
): Promise<NotificationPreferences> {
  const response = await apiClient.put("/api/v1/notifications/preferences", body, {
    headers: { "Idempotency-Key": idempotencyKey },
  })
  return notificationPreferencesSchema.parse(response.data)
}
