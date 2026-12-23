import { z } from "zod"
import { apiClient } from "@/shared/api/client"

export const INITIAL_RECONNECT_DELAY_MS = 1_000
export const MAX_RECONNECT_DELAY_MS = 30_000
export const STABLE_CONNECTION_MS = 5_000

export const wsTicketSchema = z.object({
  ticket: z.string().min(32).max(128),
  expiresAt: z.string(),
})
export type WsTicket = z.infer<typeof wsTicketSchema>

export const notificationPushMessageSchema = z.discriminatedUnion("kind", [
  z.object({
    kind: z.literal("NOTIFICATION"),
    notificationId: z.string().uuid(),
    type: z.string().min(1),
    contractId: z.string().uuid().nullable(),
    milestoneId: z.string().uuid().nullable(),
    createdAt: z.string(),
    unreadCount: z.number().int().nonnegative(),
  }),
  z.object({
    kind: z.literal("UNREAD_COUNT"),
    unreadCount: z.number().int().nonnegative(),
  }),
])
export type NotificationPushMessage = z.infer<
  typeof notificationPushMessageSchema
>

export async function issueWebSocketTicket(
  signal?: AbortSignal
): Promise<WsTicket> {
  const response = await apiClient.post("/api/v1/ws-tickets", undefined, {
    signal,
  })
  return wsTicketSchema.parse(response.data)
}

export function buildNotificationSocketUrl(ticket: string): string {
  const configuredBase =
    apiClient.defaults.baseURL || import.meta.env.VITE_API_BASE_URL || ""
  const base = new URL(configuredBase || window.location.origin, window.location.origin)
  const url = new URL("/ws/v1/notifications", base)
  url.protocol = url.protocol === "https:" ? "wss:" : "ws:"
  url.searchParams.set("ticket", ticket)
  return url.toString()
}

export function parseNotificationPushMessage(
  raw: unknown
): NotificationPushMessage | null {
  if (typeof raw !== "string") return null
  try {
    const parsed: unknown = JSON.parse(raw)
    const result = notificationPushMessageSchema.safeParse(parsed)
    return result.success ? result.data : null
  } catch {
    return null
  }
}

export function nextReconnectDelayMs(
  attempt: number,
  random: () => number = Math.random
): number {
  const exponent = Math.max(0, Math.min(attempt, 10))
  const base = Math.min(
    INITIAL_RECONNECT_DELAY_MS * 2 ** exponent,
    MAX_RECONNECT_DELAY_MS
  )
  const clampedRandom = Math.max(0, Math.min(1, random()))
  const jitterFactor = 0.8 + clampedRandom * 0.4
  return Math.min(MAX_RECONNECT_DELAY_MS, Math.round(base * jitterFactor))
}
