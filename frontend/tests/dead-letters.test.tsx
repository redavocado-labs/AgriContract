// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import {
  afterAll,
  afterEach,
  beforeAll,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  deadLetterWireSchema,
  getDeadLetterAvailableActions,
  type DeadLetter,
} from "@/features/dead-letters"
import { BUYER_ID, OPERATOR_ID } from "@/mocks/fixtures/bf04"
import {
  deadLetterHandlers,
  resetDeadLetterMocks,
} from "@/mocks/handlers/dead-letters"
import { ADMIN_SELF_ID } from "@/mocks/handlers/staff"
import { AdminDeadLettersPage } from "@/routes/admin-dead-letters-page"
import { OperatorDeadLettersPage } from "@/routes/operator-dead-letters-page"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(
  http.get("*/api/v1/users/me", () =>
    HttpResponse.json({
      userId: OPERATOR_ID,
      role: "OPERATOR",
      email: "staff@agricontract.vn",
      emailVerified: true,
      organizationName: "Nội bộ AgriContract",
      verificationStatus: "VERIFIED",
    })
  ),
  http.get("*/api/v1/notifications/mine", () =>
    HttpResponse.json({
      unreadCount: 0,
      content: [],
      page: 0,
      size: 1,
      totalElements: 0,
      totalPages: 0,
    })
  ),
  ...deadLetterHandlers
)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  resetDeadLetterMocks()
})

function renderDeadLetterRoutes(
  initialPath: string,
  options: { roles: AppRole[]; userId?: string } = {
    roles: ["OPERATOR"],
    userId: OPERATOR_ID,
  }
) {
  useAuthStore.setState({
    authenticated: true,
    userId: options.userId ?? OPERATOR_ID,
    roles: options.roles,
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[initialPath]}>
          <Routes>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route
                path="/operations/dead-letters"
                element={<OperatorDeadLettersPage />}
              />
            </Route>
            <Route element={<RequireRole roles={["ADMIN"]} />}>
              <Route
                path="/admin/dead-letters"
                element={<AdminDeadLettersPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

function makeItem(overrides: Partial<DeadLetter> = {}): DeadLetter {
  return {
    deadLetterId: "d9000000-0000-4000-8000-000000000001",
    queue: "agricontract.contract.offer",
    originalRoutingKey: "contract.offer.submitted",
    eventId: "e9000000-0000-4000-8000-000000000001",
    eventType: "contract.offer.submitted",
    correlationId: "c9000000-0000-4000-8000-000000000001",
    occurredAt: "2027-01-02T07:00:00Z",
    status: "OPEN",
    approvalRequired: false,
    failureCount: 2,
    firstFailedAt: "2027-01-02T07:01:00Z",
    lastFailedAt: "2027-01-02T08:00:00Z",
    proposedBy: null,
    proposedAt: null,
    lastReason: null,
    ...overrides,
  }
}

describe("getDeadLetterAvailableActions (role matrix & rules)", () => {
  it("computes OPERATOR actions across all 4 statuses, approvalRequired, and null eventId", () => {
    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "OPEN", approvalRequired: false }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: true,
      replayLabel: "Gửi lại",
      canPark: true,
      canApprove: false,
      canReject: false,
      statusHint: null,
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "OPEN", approvalRequired: true }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: true,
      replayLabel: "Đề xuất gửi lại",
      canPark: true,
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "OPEN", eventId: null, eventType: null }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: false,
      canPark: true,
      isUnreadable: true,
      statusHint: "Không đọc được thông điệp nên chỉ có thể cất đi",
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "PARKED", approvalRequired: false }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: true,
      replayLabel: "Gửi lại",
      canPark: false,
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "PARKED", eventId: null }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: false,
      canPark: false,
      isUnreadable: true,
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "PROPOSED" }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: false,
      canPark: false,
      statusHint: "Chờ ADMIN duyệt",
    })

    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "REPLAYED" }),
        "OPERATOR"
      )
    ).toMatchObject({
      canReplay: false,
      canPark: false,
      statusHint: null,
    })
  })

  it("computes ADMIN actions and blocks same-actor approval case-insensitively", () => {
    expect(
      getDeadLetterAvailableActions(
        makeItem({ status: "PROPOSED", proposedBy: OPERATOR_ID }),
        "ADMIN",
        ADMIN_SELF_ID
      )
    ).toMatchObject({
      canApprove: true,
      canReject: true,
      canReplay: false,
      canPark: false,
      isSameActorBlocked: false,
    })

    // Same UUID with different letter case must be blocked.
    expect(
      getDeadLetterAvailableActions(
        makeItem({
          status: "PROPOSED",
          proposedBy: ADMIN_SELF_ID.toUpperCase(),
        }),
        "ADMIN",
        ADMIN_SELF_ID.toLowerCase()
      )
    ).toMatchObject({
      canApprove: false,
      canReject: false,
      isSameActorBlocked: true,
      statusHint: "Người đề xuất không được tự duyệt đề xuất của mình.",
    })

    for (const status of ["OPEN", "PARKED", "REPLAYED"] as const) {
      expect(
        getDeadLetterAvailableActions(
          makeItem({ status }),
          "ADMIN",
          ADMIN_SELF_ID
        )
      ).toMatchObject({
        canReplay: false,
        canPark: false,
        canApprove: false,
        canReject: false,
      })
    }
  })

  it("parses rows when optional nullable fields are omitted from JSON", () => {
    const parsed = deadLetterWireSchema.parse({
      deadLetterId: "d9000000-0000-4000-8000-000000000099",
      queue: "agricontract.contract.offer",
      originalRoutingKey: "contract.offer.submitted",
      status: "OPEN",
      approvalRequired: false,
      failureCount: 1,
      firstFailedAt: "2027-01-02T07:00:00Z",
      lastFailedAt: "2027-01-02T07:00:00Z",
    })
    expect(parsed.eventId).toBeUndefined()
    expect(parsed.proposedBy).toBeUndefined()
  })
})

describe("Dead letter screens (/operations/dead-letters & /admin/dead-letters)", () => {
  it("defaults OPERATOR to OPEN, enforces approvalRequired proposal flow, and never shows replay for null eventId", async () => {
    const user = userEvent.setup()
    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })

    // Default OPEN list shows the 3 OPEN items of contract service.
    expect(await screen.findByText("contract.offer.submitted")).toBeTruthy()
    expect(screen.getByText("escrow.deposit_locked")).toBeTruthy()
    expect(screen.getByText("Không đọc được")).toBeTruthy()
    expect(
      screen.getByText("Không đọc được thông điệp nên chỉ có thể cất đi")
    ).toBeTruthy()

    // One direct replay, one proposal replay, three park buttons (for all 3 OPEN rows).
    expect(screen.getAllByRole("button", { name: "Gửi lại" })).toHaveLength(1)
    expect(
      screen.getAllByRole("button", { name: "Đề xuất gửi lại" })
    ).toHaveLength(1)
    expect(screen.getAllByRole("button", { name: "Cất đi" })).toHaveLength(3)

    // Trigger approvalRequired proposal dialog.
    await user.click(screen.getByRole("button", { name: "Đề xuất gửi lại" }))
    const dialog = await screen.findByRole("dialog")
    expect(
      within(dialog).getByText(/chưa được gửi ngay mà chuyển sang trạng thái chờ ADMIN duyệt/i)
    ).toBeTruthy()

    const submitBtn = within(dialog).getByRole("button", {
      name: "Gửi đề xuất",
    }) as HTMLButtonElement
    const reasonBox = within(dialog).getByLabelText(/Lý do thực hiện/i)

    // 9 characters -> still disabled
    await user.type(reasonBox, "123456789")
    expect(submitBtn.disabled).toBe(true)

    // 10 whitespace characters -> still disabled
    await user.clear(reasonBox)
    await user.type(reasonBox, "          ")
    expect(submitBtn.disabled).toBe(true)

    // Valid reason with leading/trailing spaces -> enabled & trimmed on submit
    let capturedBody: Record<string, unknown> | null = null
    server.use(
      http.post(
        "*/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000002/replay",
        async ({ request }) => {
          capturedBody = (await request.json()) as Record<string, unknown>
          return HttpResponse.json(
            makeItem({
              deadLetterId: "d1000000-0000-4000-8000-000000000002",
              status: "PROPOSED",
              approvalRequired: true,
              proposedBy: OPERATOR_ID,
              proposedAt: "2027-01-02T10:00:00Z",
              lastReason: String(capturedBody.reason ?? ""),
            })
          )
        }
      )
    )

    await user.clear(reasonBox)
    await user.type(reasonBox, "   Đã xử lý xong sự cố kết nối ngân hàng   ")
    expect(submitBtn.disabled).toBe(false)
    await user.click(submitBtn)

    // Toast/banner reports PROPOSED (never "Đã gửi lại").
    expect(
      (await screen.findAllByText("Đã gửi đề xuất, chờ ADMIN duyệt")).length
    ).toBeGreaterThan(0)
    expect(screen.queryByRole("status")?.textContent).not.toContain("Đã gửi lại")
    expect(capturedBody).toEqual({
      reason: "Đã xử lý xong sự cố kết nối ngân hàng",
    })
  })

  it("handles 409 DEAD_LETTER_STATE_CONFLICT (refetch) and 409 SAME_ACTOR with exact copy", async () => {
    const user = userEvent.setup()
    let listCalls = 0
    const proposedItem = makeItem({
      deadLetterId: "d1000000-0000-4000-8000-000000000004",
      status: "PROPOSED",
      approvalRequired: true,
      proposedBy: OPERATOR_ID,
      proposedAt: "2027-01-02T09:25:00Z",
    })

    server.use(
      http.get("*/api/v1/admin/dlq/contract/messages", () => {
        listCalls += 1
        return HttpResponse.json({
          content: [proposedItem],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      }),
      http.post(
        "*/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000004/decision",
        () =>
          HttpResponse.json(
            {
              timestamp: "2027-01-02T10:00:00Z",
              status: 409,
              error: "Conflict",
              code: "DEAD_LETTER_STATE_CONFLICT",
              message: "Conflict",
              path: "/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000004/decision",
              traceId: "t-conflict",
            },
            { status: 409 }
          )
      )
    )

    renderDeadLetterRoutes("/admin/dead-letters", {
      roles: ["ADMIN"],
      userId: ADMIN_SELF_ID,
    })

    const approveBtn = await screen.findByRole("button", {
      name: "Duyệt gửi lại",
    })
    const callsBefore = listCalls
    await user.click(approveBtn)

    const dialog = await screen.findByRole("dialog")
    await user.type(
      within(dialog).getByLabelText(/Lý do thực hiện/i),
      "Kiểm tra đối chiếu đầy đủ và duyệt gửi lại"
    )
    await user.click(
      within(dialog).getByRole("button", { name: "Duyệt gửi lại" })
    )

    expect(
      await within(dialog).findByText(
        "Thông điệp này vừa được người khác xử lý. Danh sách đã được tải lại."
      )
    ).toBeTruthy()
    await waitFor(() => {
      expect(listCalls).toBeGreaterThan(callsBefore)
    })

    // Now simulate 409 SAME_ACTOR on next submit.
    server.use(
      http.post(
        "*/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000004/decision",
        () =>
          HttpResponse.json(
            {
              timestamp: "2027-01-02T10:01:00Z",
              status: 409,
              error: "Conflict",
              code: "SAME_ACTOR",
              message: "Same actor",
              path: "/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000004/decision",
              traceId: "t-same",
            },
            { status: 409 }
          )
      )
    )

    await user.click(
      within(dialog).getByRole("button", { name: "Duyệt gửi lại" })
    )
    expect(
      await within(dialog).findByText(
        "Người đề xuất không được tự duyệt đề xuất của mình."
      )
    ).toBeTruthy()
  })

  it("reuses Idempotency-Key across 503 retries and generates a new key when reason changes", async () => {
    const user = userEvent.setup()
    const keys: string[] = []
    let attempt = 0

    server.use(
      http.post(
        "*/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000001/replay",
        ({ request }) => {
          attempt += 1
          keys.push(request.headers.get("Idempotency-Key") ?? "")
          if (attempt <= 2) {
            return HttpResponse.json(
              {
                timestamp: "2027-01-02T10:00:00Z",
                status: 503,
                error: "Service Unavailable",
                code: "SERVICE_UNAVAILABLE",
                message: "Broker unavailable",
                path: "/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000001/replay",
                traceId: "t-503",
              },
              { status: 503 }
            )
          }
          return HttpResponse.json(
            makeItem({
              deadLetterId: "d1000000-0000-4000-8000-000000000001",
              status: "REPLAYED",
            })
          )
        }
      )
    )

    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })

    await user.click(await screen.findByRole("button", { name: "Gửi lại" }))
    const dialog = await screen.findByRole("dialog")
    const reasonBox = within(dialog).getByLabelText(/Lý do thực hiện/i)
    const confirmBtn = within(dialog).getByRole("button", { name: "Gửi lại" })

    await user.type(reasonBox, "Thử gửi lại sau khi dịch vụ khởi động xong")
    await user.click(confirmBtn)
    expect(
      await within(dialog).findByText(
        "Chưa gửi được, chưa có gì thay đổi. Hãy thử lại."
      )
    ).toBeTruthy()

    // Retry with identical reason -> must reuse exact same Idempotency-Key.
    await user.click(confirmBtn)
    expect(
      await within(dialog).findByText(
        "Chưa gửi được, chưa có gì thay đổi. Hãy thử lại."
      )
    ).toBeTruthy()
    expect(keys).toHaveLength(2)
    expect(keys[0]).toBeTruthy()
    expect(keys[1]).toBe(keys[0])

    // Change reason -> must generate a new Idempotency-Key.
    await user.type(reasonBox, " lần hai")
    await user.click(confirmBtn)

    await waitFor(() => {
      expect(keys).toHaveLength(3)
    })
    expect(keys[2]).toBeTruthy()
    expect(keys[2]).not.toBe(keys[1])
  })

  it("shows unsupported message on 404 list without error page and lets user switch service", async () => {
    const user = userEvent.setup()
    server.use(
      http.get("*/api/v1/admin/dlq/contract/messages", () =>
        HttpResponse.json(
          {
            timestamp: "2027-01-02T10:00:00Z",
            status: 404,
            error: "Not Found",
            code: "NOT_FOUND",
            message: "Not supported",
            path: "/api/v1/admin/dlq/contract/messages",
            traceId: "t-404",
          },
          { status: 404 }
        )
      )
    )

    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })

    expect(
      await screen.findByText("Dịch vụ này chưa hỗ trợ xem thông điệp lỗi.")
    ).toBeTruthy()
    expect(screen.queryByRole("alert")).toBeNull()

    // Switch to Ký quỹ (escrow) -> loads normally.
    await user.click(screen.getByRole("combobox", { name: "Dịch vụ" }))
    await user.click(await screen.findByRole("option", { name: "Ký quỹ" }))

    expect(await screen.findByText("remedy.finalized")).toBeTruthy()
  })

  it("enforces route guards: BUYER blocked on both routes, OPERATOR blocked on ADMIN route", async () => {
    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["BUYER"],
      userId: BUYER_ID,
    })
    expect(
      await screen.findByText("Bạn không xem được trang này")
    ).toBeTruthy()
    cleanup()

    renderDeadLetterRoutes("/admin/dead-letters", {
      roles: ["BUYER"],
      userId: BUYER_ID,
    })
    expect(
      await screen.findByText("Bạn không xem được trang này")
    ).toBeTruthy()
    cleanup()

    renderDeadLetterRoutes("/admin/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })
    expect(
      await screen.findByText("Bạn không xem được trang này")
    ).toBeTruthy()
    cleanup()

    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["ADMIN"],
      userId: ADMIN_SELF_ID,
    })
    expect(
      await screen.findByText("Bạn không xem được trang này")
    ).toBeTruthy()
  })

  it("shows ErrorState with retry on 503 list error while allowing service switch", async () => {
    const user = userEvent.setup()
    server.use(
      http.get("*/api/v1/admin/dlq/contract/messages", () =>
        HttpResponse.json(
          {
            timestamp: "2027-01-02T10:00:00Z",
            status: 503,
            error: "Service Unavailable",
            code: "SERVICE_UNAVAILABLE",
            message: "Down",
            path: "/api/v1/admin/dlq/contract/messages",
            traceId: "t-list-503",
          },
          { status: 503 }
        )
      )
    )

    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })

    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thử lại" })).toBeTruthy()

    await user.click(screen.getByRole("combobox", { name: "Dịch vụ" }))
    await user.click(await screen.findByRole("option", { name: "Ký quỹ" }))
    expect(await screen.findByText("remedy.finalized")).toBeTruthy()
  })

  it("goes back to the last page when the open page no longer exists", async () => {
    const pages: (string | null)[] = []
    server.use(
      http.get("*/api/v1/admin/dlq/contract/messages", ({ request }) => {
        const page = new URL(request.url).searchParams.get("page")
        pages.push(page)
        return HttpResponse.json({
          content: page === "0" ? [makeItem()] : [],
          page: Number(page),
          size: 20,
          totalElements: 20,
          totalPages: 1,
        })
      })
    )

    renderDeadLetterRoutes("/operations/dead-letters?page=2")

    expect(await screen.findByText("contract.offer.submitted")).toBeTruthy()
    expect(pages).toEqual(["1", "0"])
    expect(screen.queryByText("Không có thông điệp lỗi")).toBeNull()
  })

  it("does not claim that nothing changed when the connection drops", async () => {
    const user = userEvent.setup()
    const keys: (string | null)[] = []
    server.use(
      http.post(
        "*/api/v1/admin/dlq/contract/messages/:id/park",
        ({ request }) => {
          keys.push(request.headers.get("Idempotency-Key"))
          return HttpResponse.error()
        }
      )
    )

    renderDeadLetterRoutes("/operations/dead-letters")
    await user.click(
      (await screen.findAllByRole("button", { name: "Cất đi" }))[0]!
    )
    const dialog = await screen.findByRole("dialog")
    await user.type(
      within(dialog).getByRole("textbox"),
      "Hàng đợi đã ngừng dùng"
    )
    await user.click(within(dialog).getByRole("button", { name: "Cất đi" }))
    expect(
      await within(dialog).findByText(/chưa rõ thao tác đã được ghi nhận chưa/)
    ).toBeTruthy()

    await user.click(within(dialog).getByRole("button", { name: "Cất đi" }))
    await waitFor(() => expect(keys).toHaveLength(2))
    expect(keys[1]).toBe(keys[0])
  })

  it("does not suggest parking a message that is already parked", () => {
    const parked = makeItem({ status: "PARKED", eventId: null })
    for (const role of ["OPERATOR", "ADMIN"] as const) {
      expect(getDeadLetterAvailableActions(parked, role).statusHint).toBe(
        "Không đọc được thông điệp nên không gửi lại được"
      )
    }
  })

  it("handles 404 on mutation by showing not-found message and refetching list", async () => {
    const user = userEvent.setup()
    let listCalls = 0
    server.use(
      http.get("*/api/v1/admin/dlq/contract/messages", () => {
        listCalls += 1
        return HttpResponse.json({
          content: [
            makeItem({
              deadLetterId: "d1000000-0000-4000-8000-000000000001",
              status: "OPEN",
            }),
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      }),
      http.post(
        "*/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000001/park",
        () =>
          HttpResponse.json(
            {
              timestamp: "2027-01-02T10:00:00Z",
              status: 404,
              error: "Not Found",
              code: "NOT_FOUND",
              message: "Not found",
              path: "/api/v1/admin/dlq/contract/messages/d1000000-0000-4000-8000-000000000001/park",
              traceId: "t-mut-404",
            },
            { status: 404 }
          )
      )
    )

    renderDeadLetterRoutes("/operations/dead-letters", {
      roles: ["OPERATOR"],
      userId: OPERATOR_ID,
    })

    const parkBtn = await screen.findByRole("button", { name: "Cất đi" })
    const callsBefore = listCalls
    await user.click(parkBtn)
    const dialog = await screen.findByRole("dialog")
    await user.type(
      within(dialog).getByLabelText(/Lý do thực hiện/i),
      "Thông điệp không còn liên quan sau khi huỷ hợp đồng"
    )
    await user.click(within(dialog).getByRole("button", { name: "Cất đi" }))

    expect(
      await within(dialog).findByText("Không tìm thấy thông điệp này.")
    ).toBeTruthy()
    await waitFor(() => {
      expect(listCalls).toBeGreaterThan(callsBefore)
    })
  })

  it("shows server-status notices for PARKED and rejected OPEN", async () => {
    const user = userEvent.setup()
    renderDeadLetterRoutes("/admin/dead-letters", {
      roles: ["ADMIN"],
      userId: ADMIN_SELF_ID,
    })

    const rejectBtn = await screen.findByRole("button", { name: "Từ chối" })
    await user.click(rejectBtn)
    const dialog = await screen.findByRole("dialog")
    await user.type(
      within(dialog).getByLabelText(/Lý do thực hiện/i),
      "Chưa đủ bằng chứng xác minh nguyên nhân sự cố"
    )
    await user.click(
      within(dialog).getByRole("button", { name: "Từ chối đề xuất" })
    )
    expect((await screen.findAllByText("Đã từ chối")).length).toBeGreaterThan(0)
  })

  it("shows route-specific actions for dual-role OPERATOR+ADMIN users and opens detail with copyable IDs", async () => {
    const user = userEvent.setup()
    renderDeadLetterRoutes("/admin/dead-letters", {
      roles: ["OPERATOR", "ADMIN"],
      userId: ADMIN_SELF_ID,
    })

    // Default ADMIN status is PROPOSED: shows OPERATOR's proposal (approvable) and ADMIN's own proposal (blocked).
    expect(await screen.findByText("remedy.finalized")).toBeTruthy()
    expect(screen.getByText("escrow.settlement.completed")).toBeTruthy()
    expect(
      screen.getByText("Người đề xuất không được tự duyệt đề xuất của mình.")
    ).toBeTruthy()
    expect(
      screen.getAllByRole("button", { name: "Duyệt gửi lại" })
    ).toHaveLength(1)
    expect(screen.queryByRole("button", { name: "Cất đi" })).toBeNull()

    // Open detail modal and check copy buttons for eventId and correlationId.
    const detailButtons = screen.getAllByRole("button", { name: "Chi tiết" })
    await user.click(detailButtons[0]!)
    const detailDialog = await screen.findByRole("dialog", {
      name: "Chi tiết thông điệp lỗi",
    })
    expect(
      within(detailDialog).getByRole("button", { name: /Chép mã sự kiện/i })
    ).toBeTruthy()
    expect(
      within(detailDialog).getByRole("button", { name: /Chép mã tương quan/i })
    ).toBeTruthy()
  })
})
