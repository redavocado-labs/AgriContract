import { http, HttpResponse } from "msw"
import type {
  NotificationItem,
  NotificationPreferences,
} from "@/features/notifications"
import { CONTRACT_2_ID, CONTRACT_ID } from "../fixtures/bf04"

const MILESTONE_1_ID = "a1100000-0000-4000-8000-000000000001"
const MILESTONE_2_ID = "a1100000-0000-4000-8000-000000000002"

function initialNotifications(): NotificationItem[] {
  const now = Date.now()
  return [
    {
      notificationId: "e1000000-0000-4000-8000-000000000001",
      type: "MILESTONE_WEIGHED",
      contractId: CONTRACT_ID,
      milestoneId: MILESTONE_1_ID,
      createdAt: new Date(now - 20 * 60 * 1000).toISOString(),
      readAt: null,
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000002",
      type: "CONTRACT_TERMS_REVISED",
      contractId: CONTRACT_2_ID,
      milestoneId: null,
      createdAt: new Date(now - 2 * 60 * 60 * 1000).toISOString(),
      readAt: null,
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000003",
      type: "MILESTONE_CONFIRMED",
      contractId: CONTRACT_ID,
      milestoneId: MILESTONE_2_ID,
      createdAt: new Date(now - 24 * 60 * 60 * 1000).toISOString(),
      readAt: new Date(now - 22 * 60 * 60 * 1000).toISOString(),
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000004",
      type: "USER_KYC_RESULT",
      contractId: null,
      milestoneId: null,
      createdAt: new Date(now - 72 * 60 * 60 * 1000).toISOString(),
      readAt: new Date(now - 70 * 60 * 60 * 1000).toISOString(),
    },
  ]
}

function initialPreferences(): NotificationPreferences {
  return {
    email: {
      contract: true,
      delivery: true,
      dispute: true,
      money: true,
    },
  }
}

let notificationsStore: NotificationItem[] = initialNotifications()
let preferencesStore: NotificationPreferences = initialPreferences()

export function resetNotificationMocks() {
  notificationsStore = initialNotifications()
  preferencesStore = initialPreferences()
}

function mockMode(): string {
  if (typeof window === "undefined") return ""
  return window.sessionStorage.getItem("bf04.mock") ?? ""
}

export const notificationHandlers = [
  http.get("*/api/v1/notifications/mine", ({ request }) => {
    const mode = mockMode()
    if (mode === "error") {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 503,
          error: "Service Unavailable",
          code: "NOTIFICATION_SERVICE_UNAVAILABLE",
          message: "Service unavailable",
          path: "/api/v1/notifications/mine",
          traceId: "bf04-notif-503",
        },
        { status: 503 }
      )
    }

    const url = new URL(request.url)
    const unreadParam = url.searchParams.get("unread")
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )

    if (mode === "empty") {
      return HttpResponse.json({
        unreadCount: 0,
        content: [],
        page,
        size,
        totalElements: 0,
        totalPages: 0,
      })
    }

    const unreadCount = notificationsStore.filter((n) => n.readAt === null).length
    const filtered =
      unreadParam === "true"
        ? notificationsStore.filter((n) => n.readAt === null)
        : unreadParam === "false"
          ? notificationsStore.filter((n) => n.readAt !== null)
          : notificationsStore

    const start = page * size
    const content = filtered.slice(start, start + size)
    return HttpResponse.json({
      unreadCount,
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    })
  }),

  http.post("*/api/v1/notifications/mine/read", async ({ request }) => {
    const body = (await request.json().catch(() => ({}))) as {
      notificationIds?: string[]
    }
    const now = new Date().toISOString()
    const targetIds = body.notificationIds
    notificationsStore = notificationsStore.map((item) => {
      if (item.readAt !== null) return item
      if (!targetIds || targetIds.includes(item.notificationId)) {
        return { ...item, readAt: now }
      }
      return item
    })
    return new HttpResponse(null, { status: 204 })
  }),

  http.get("*/api/v1/notifications/preferences", () => {
    return HttpResponse.json(preferencesStore)
  }),

  http.put("*/api/v1/notifications/preferences", async ({ request }) => {
    const body = (await request.json()) as NotificationPreferences
    preferencesStore = {
      email: {
        contract: Boolean(body.email?.contract),
        delivery: Boolean(body.email?.delivery),
        dispute: Boolean(body.email?.dispute),
        money: Boolean(body.email?.money),
      },
    }
    return HttpResponse.json(preferencesStore)
  }),

  http.post("*/api/v1/ws-tickets", () => {
    return HttpResponse.json(
      {
        ticket: "bf04-mock-ws-ticket-00000000000000000001",
        expiresAt: new Date(Date.now() + 30_000).toISOString(),
      },
      { status: 201 }
    )
  }),
]
