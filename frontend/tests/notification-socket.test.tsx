// @vitest-environment jsdom
import { act, cleanup, render } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import {
  INITIAL_RECONNECT_DELAY_MS,
  MAX_RECONNECT_DELAY_MS,
  buildNotificationSocketUrl,
  nextReconnectDelayMs,
  notificationKeys,
  parseNotificationPushMessage,
  useMyNotifications,
  useNotificationSocket,
  useNotificationSocketStore,
  useUnreadNotificationCount,
  type NotificationSocketLike,
} from "@/features/notifications"
import { useAuthStore } from "@/shared/auth/auth-store"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn().mockResolvedValue(undefined),
  refreshAccessToken: vi.fn().mockResolvedValue("secret-jwt-token"),
}))

class FakeWebSocket implements NotificationSocketLike {
  readonly url: string
  onopen: ((event: Event) => void) | null = null
  onmessage: ((event: MessageEvent) => void) | null = null
  onerror: ((event: Event) => void) | null = null
  onclose: ((event: CloseEvent) => void) | null = null
  closed = false
  sendCalled = false

  constructor(url: string) {
    this.url = url
  }

  send() {
    this.sendCalled = true
  }

  close() {
    this.closed = true
  }

  emitOpen() {
    this.onopen?.(new Event("open"))
  }

  emitMessage(data: unknown) {
    this.onmessage?.(new MessageEvent("message", { data }))
  }

  emitClose() {
    this.closed = true
    this.onclose?.(new CloseEvent("close"))
  }
}

const server = setupServer()

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  vi.useFakeTimers({
    toFake: ["setTimeout", "clearTimeout", "setInterval", "clearInterval"],
  })
  useNotificationSocketStore.setState({ connected: false })
  useAuthStore.setState({
    authenticated: true,
    token: "secret-jwt-token-v1",
    userId: "11111111-1111-4111-8111-111111111111",
    roles: ["BUYER"],
    status: "ready",
  })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.useRealTimers()
})

async function flushAsync() {
  for (let i = 0; i < 6; i += 1) {
    await new Promise<void>((resolve) => setImmediate(resolve))
  }
}

describe("Notification WebSocket helpers", () => {
  it("builds ws URL from apiClient base and excludes Keycloak token", () => {
    const ticket = "ticket-12345678901234567890123456789012"
    const url = buildNotificationSocketUrl(ticket)
    expect(url).toBe(
      `ws://localhost:8080/ws/v1/notifications?ticket=${ticket}`
    )
    expect(url).not.toContain("secret-jwt-token")
  })

  it("parses valid NOTIFICATION and UNREAD_COUNT pushes and ignores anything else", () => {
    const notifRaw = JSON.stringify({
      kind: "NOTIFICATION",
      notificationId: "e1000000-0000-4000-8000-000000000001",
      type: "CONTRACT_OFFER_RECEIVED",
      contractId: "a1000000-0000-4000-8000-000000000001",
      milestoneId: null,
      createdAt: "2026-12-23T10:00:00Z",
      unreadCount: 4,
    })
    expect(parseNotificationPushMessage(notifRaw)).toEqual({
      kind: "NOTIFICATION",
      notificationId: "e1000000-0000-4000-8000-000000000001",
      type: "CONTRACT_OFFER_RECEIVED",
      contractId: "a1000000-0000-4000-8000-000000000001",
      milestoneId: null,
      createdAt: "2026-12-23T10:00:00Z",
      unreadCount: 4,
    })

    expect(
      parseNotificationPushMessage(
        JSON.stringify({ kind: "UNREAD_COUNT", unreadCount: 0 })
      )
    ).toEqual({ kind: "UNREAD_COUNT", unreadCount: 0 })

    expect(parseNotificationPushMessage("{not-json")).toBeNull()
    expect(parseNotificationPushMessage(JSON.stringify({ kind: "PING" }))).toBeNull()
    expect(
      parseNotificationPushMessage(
        JSON.stringify({ kind: "UNREAD_COUNT", unreadCount: -1 })
      )
    ).toBeNull()
    expect(parseNotificationPushMessage(12345)).toBeNull()
  })

  it("doubles reconnect delay from 1s up to 30s with jitter", () => {
    const mid = () => 0.5
    expect(nextReconnectDelayMs(0, mid)).toBe(INITIAL_RECONNECT_DELAY_MS)
    expect(nextReconnectDelayMs(1, mid)).toBe(2_000)
    expect(nextReconnectDelayMs(2, mid)).toBe(4_000)
    expect(nextReconnectDelayMs(3, mid)).toBe(8_000)
    expect(nextReconnectDelayMs(4, mid)).toBe(16_000)
    expect(nextReconnectDelayMs(5, mid)).toBe(MAX_RECONNECT_DELAY_MS)
    expect(nextReconnectDelayMs(8, mid)).toBe(MAX_RECONNECT_DELAY_MS)
  })
})

describe("useNotificationSocket lifecycle", () => {
  function mountSocketHarness(
    sockets: FakeWebSocket[],
    queryClient: QueryClient
  ) {
    function Harness() {
      useNotificationSocket({
        enabled: true,
        random: () => 0.5,
        stableConnectionMs: 5_000,
        createSocket: (url) => {
          const ws = new FakeWebSocket(url)
          sockets.push(ws)
          return ws
        },
      })
      useMyNotifications({ page: 0, size: 20 })
      useUnreadNotificationCount()
      return null
    }
    return render(
      <QueryClientProvider client={queryClient}>
        <Harness />
      </QueryClientProvider>
    )
  }

  it("issues a new ticket on reconnect, refetches list and count, sets count from pushes, and never sends", async () => {
    let ticketCounter = 0
    let mineCalls = 0
    let unreadCalls = 0

    server.use(
      http.post("*/api/v1/ws-tickets", () => {
        ticketCounter += 1
        return HttpResponse.json(
          {
            ticket: `ticket-run-${String(ticketCounter).padStart(25, "0")}`,
            expiresAt: "2026-12-23T12:00:30Z",
          },
          { status: 201 }
        )
      }),
      http.get("*/api/v1/notifications/mine", ({ request }) => {
        const url = new URL(request.url)
        if (url.searchParams.get("unread") === "true") {
          unreadCalls += 1
        } else {
          mineCalls += 1
        }
        return HttpResponse.json({
          unreadCount: 2,
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
        })
      })
    )

    const sockets: FakeWebSocket[] = []
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    mountSocketHarness(sockets, queryClient)

    await act(async () => {
      await flushAsync()
    })

    expect(ticketCounter).toBe(1)
    expect(sockets).toHaveLength(1)
    expect(sockets[0]!.url).toContain("ticket=ticket-run-0000000000000000000000001")

    const mineBeforeOpen = mineCalls
    const unreadBeforeOpen = unreadCalls

    await act(async () => {
      sockets[0]!.emitOpen()
      await flushAsync()
    })

    expect(useNotificationSocketStore.getState().connected).toBe(true)
    expect(mineCalls).toBeGreaterThan(mineBeforeOpen)
    expect(unreadCalls).toBeGreaterThan(unreadBeforeOpen)

    const mineBeforePush = mineCalls
    await act(async () => {
      sockets[0]!.emitMessage(
        JSON.stringify({
          kind: "NOTIFICATION",
          notificationId: "e1000000-0000-4000-8000-000000000099",
          type: "CONTRACT_SIGNATURE_RECORDED",
          contractId: "a1000000-0000-4000-8000-000000000001",
          milestoneId: null,
          createdAt: "2026-12-23T10:00:00Z",
          unreadCount: 7,
        })
      )
      await flushAsync()
    })

    expect(queryClient.getQueryData(notificationKeys.unreadCount)).toBe(7)
    expect(mineCalls).toBeGreaterThan(mineBeforePush)

    await act(async () => {
      sockets[0]!.emitMessage(
        JSON.stringify({ kind: "UNREAD_COUNT", unreadCount: 3 })
      )
      sockets[0]!.emitMessage("garbage-not-json")
      sockets[0]!.emitMessage(JSON.stringify({ kind: "UNKNOWN_KIND" }))
      await flushAsync()
    })

    expect(queryClient.getQueryData(notificationKeys.unreadCount)).toBe(3)
    expect(sockets[0]!.sendCalled).toBe(false)

    // Drop connection and verify reconnect requests a brand-new ticket and refetches.
    await act(async () => {
      sockets[0]!.emitClose()
      await vi.advanceTimersByTimeAsync(1_000)
      await flushAsync()
    })

    expect(ticketCounter).toBe(2)
    expect(sockets).toHaveLength(2)
    expect(sockets[1]!.url).toContain("ticket=ticket-run-0000000000000000000000002")

    const mineBeforeReconnectOpen = mineCalls
    const unreadBeforeReconnectOpen = unreadCalls
    await act(async () => {
      sockets[1]!.emitOpen()
      await flushAsync()
    })

    expect(mineCalls).toBeGreaterThan(mineBeforeReconnectOpen)
    expect(unreadCalls).toBeGreaterThan(unreadBeforeReconnectOpen)
  })

  it("closes socket and stops reconnecting on logout", async () => {
    let ticketCalls = 0
    server.use(
      http.post("*/api/v1/ws-tickets", () => {
        ticketCalls += 1
        return HttpResponse.json(
          {
            ticket: `logout-ticket-${String(ticketCalls).padStart(22, "0")}`,
            expiresAt: "2026-12-23T12:00:30Z",
          },
          { status: 201 }
        )
      }),
      http.get("*/api/v1/notifications/mine", () =>
        HttpResponse.json({
          unreadCount: 0,
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
        })
      )
    )

    const sockets: FakeWebSocket[] = []
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    mountSocketHarness(sockets, queryClient)

    await act(async () => {
      await flushAsync()
      sockets[0]!.emitOpen()
    })
    expect(sockets[0]!.closed).toBe(false)

    await act(async () => {
      useAuthStore.setState({
        authenticated: false,
        token: undefined,
        userId: undefined,
        roles: [],
      })
      await vi.advanceTimersByTimeAsync(35_000)
      await flushAsync()
    })

    expect(sockets[0]!.closed).toBe(true)
    expect(useNotificationSocketStore.getState().connected).toBe(false)
    expect(ticketCalls).toBe(1)
  })

  it("stops on 401 ticket failure until the session token is renewed", async () => {
    let ticketCalls = 0
    let rejectWith401 = true
    server.use(
      http.post("*/api/v1/ws-tickets", () => {
        ticketCalls += 1
        if (rejectWith401) {
          return HttpResponse.json(
            {
              timestamp: "2026-12-23T10:00:00Z",
              status: 401,
              error: "Unauthorized",
              code: "UNAUTHORIZED",
              message: "Expired",
              path: "/api/v1/ws-tickets",
              traceId: "t-401",
            },
            { status: 401 }
          )
        }
        return HttpResponse.json(
          {
            ticket: "renewed-ticket-0000000000000000000000001",
            expiresAt: "2026-12-23T12:00:30Z",
          },
          { status: 201 }
        )
      }),
      http.get("*/api/v1/notifications/mine", () =>
        HttpResponse.json({
          unreadCount: 0,
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
        })
      )
    )

    const sockets: FakeWebSocket[] = []
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    mountSocketHarness(sockets, queryClient)

    await act(async () => {
      await flushAsync()
      await vi.advanceTimersByTimeAsync(60_000)
      await flushAsync()
    })

    expect(ticketCalls).toBe(1)
    expect(sockets).toHaveLength(0)

    rejectWith401 = false
    await act(async () => {
      useAuthStore.setState({ token: "secret-jwt-token-v2" })
      await flushAsync()
    })

    expect(ticketCalls).toBe(2)
    expect(sockets).toHaveLength(1)
  })
})
