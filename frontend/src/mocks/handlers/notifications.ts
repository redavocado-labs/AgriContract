import { bypass, http, HttpResponse } from "msw"
import type {
  NotificationItem,
  NotificationPreferences,
} from "@/features/notifications"

const FALLBACK_CONTRACT_A = "a1000000-0000-4000-8000-000000000001"
const FALLBACK_CONTRACT_B = "a1000000-0000-4000-8000-000000000002"
const FALLBACK_MILESTONE_A = "b1000000-0000-4000-8000-000000000001"

function initialNotifications(): NotificationItem[] {
  const now = Date.now()
  return [
    {
      notificationId: "e1000000-0000-4000-8000-000000000001",
      type: "MILESTONE_FUNDED",
      contractId: FALLBACK_CONTRACT_A,
      milestoneId: FALLBACK_MILESTONE_A,
      createdAt: new Date(now - 20 * 60 * 1000).toISOString(),
      readAt: null,
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000002",
      type: "CONTRACT_TERMS_REVISED",
      contractId: FALLBACK_CONTRACT_B,
      milestoneId: null,
      createdAt: new Date(now - 2 * 60 * 60 * 1000).toISOString(),
      readAt: null,
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000003",
      type: "MILESTONE_SETTLED",
      contractId: FALLBACK_CONTRACT_A,
      milestoneId: FALLBACK_MILESTONE_A,
      createdAt: new Date(now - 24 * 60 * 60 * 1000).toISOString(),
      readAt: new Date(now - 22 * 60 * 60 * 1000).toISOString(),
    },
    {
      notificationId: "e1000000-0000-4000-8000-000000000004",
      type: "KYC_APPROVED",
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
let liveSynced = false

export function resetNotificationMocks() {
  notificationsStore = initialNotifications()
  preferencesStore = initialPreferences()
  liveSynced = false
}

async function syncRealContractIds(request: Request) {
  if (liveSynced || typeof window === "undefined") return
  if (import.meta.env.VITE_MOCK_API !== "planned") return
  liveSynced = true

  const authHeader = request.headers.get("Authorization")
  if (!authHeader) return
  const baseUrl = import.meta.env.VITE_API_BASE_URL || window.location.origin

  for (const role of ["BUYER", "SELLER"] as const) {
    try {
      const res = await fetch(
        bypass(
          new Request(
            `${baseUrl}/api/v1/contracts?role=${role}&page=0&size=5`,
            { headers: { Authorization: authHeader } }
          )
        )
      )
      if (!res.ok) continue
      const payload = (await res.json()) as {
        content?: Array<{
          contractId?: string
          milestones?: Array<{ milestoneId?: string }>
        }>
      }
      const list = payload.content ?? []
      if (list.length === 0) continue

      const first = list[0]
      const second = list[1] ?? first
      const firstMilestoneId = first?.milestones?.[0]?.milestoneId ?? null

      notificationsStore = notificationsStore.map((item) => {
        if (item.contractId === FALLBACK_CONTRACT_A && first?.contractId) {
          return {
            ...item,
            contractId: first.contractId,
            milestoneId: firstMilestoneId,
          }
        }
        if (item.contractId === FALLBACK_CONTRACT_B && second?.contractId) {
          return {
            ...item,
            contractId: second.contractId,
          }
        }
        return item
      })
      return
    } catch {
      /* Keep fallback IDs when backend is offline. */
    }
  }
}

export const notificationHandlers = [
  // TODO(api): in-app-notifications
  http.get("*/api/v1/notifications/mine", async ({ request }) => {
    await syncRealContractIds(request)
    const url = new URL(request.url)
    const unreadParam = url.searchParams.get("unread")
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )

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

  // TODO(api): in-app-notifications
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

  // TODO(api): notification-preferences
  http.get("*/api/v1/notifications/preferences", () => {
    return HttpResponse.json(preferencesStore)
  }),

  // TODO(api): notification-preferences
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
]
