// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { http, HttpResponse } from "msw"
import { MemoryRouter, Route, Routes } from "react-router-dom"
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

import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  creatableStaffRoles,
  staffErrorMessage,
} from "@/features/staff"
import {
  ADMIN_SELF_ID,
  INSPECTOR_1_ID,
  resetStaffMocks,
  staffHandlers,
} from "@/mocks/handlers/staff"
import { AdminStaffPage } from "@/routes/admin-staff-page"
import { OperatorInspectorsPage } from "@/routes/operator-inspectors-page"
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
      userId: ADMIN_SELF_ID,
      role: "ADMIN",
      email: "admin1@agricontract.vn",
      emailVerified: true,
      organizationName: "Quản trị AgriContract",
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
  ...staffHandlers
)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  resetStaffMocks()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderRoutes(initialPath: string, roles: AppRole[], userId = ADMIN_SELF_ID) {
  useAuthStore.setState({
    authenticated: true,
    userId,
    roles,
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
            <Route element={<RequireRole roles={["ADMIN"]} />}>
              <Route path="/admin/staff" element={<AdminStaffPage />} />
            </Route>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route
                path="/operations/inspectors"
                element={<OperatorInspectorsPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

function makeApiError(status: number, code: string) {
  return new AxiosError(
    code,
    "ERR_BAD_REQUEST",
    undefined,
    undefined,
    {
      status,
      statusText: "Error",
      headers: {},
      config: { headers: new AxiosHeaders() },
      data: {
        timestamp: "2026-12-23T10:00:00Z",
        status,
        error: "Error",
        code,
        message: "Raw English message that must never appear",
        path: "/api/v1/admin/staff",
        traceId: "trace-1",
      },
    }
  )
}

describe("Staff error mapping (spec §4)", () => {
  const cases: Array<[number, string, string]> = [
    [403, "SELF_STAFF_LOCK", "Bạn không thể tự khoá tài khoản của mình."],
    [
      409,
      "LAST_ADMIN_PROTECTED",
      "Đây là quản trị viên đang hoạt động cuối cùng nên không khoá được.",
    ],
    [409, "USER_ALREADY_EXISTS", "Email này đã có tài khoản."],
    [409, "EMAIL_ALREADY_CLAIMED", "Email này đã có tài khoản."],
    [409, "STAFF_ACCOUNT_LOCKED", "Tài khoản này đang bị khoá."],
    [
      400,
      "STAFF_ROLE_NOT_AVAILABLE",
      "Không tạo được tài khoản với vai trò này.",
    ],
    [409, "NOT_AN_INSPECTOR", "Tài khoản này không phải giám định viên."],
    [
      503,
      "IDENTITY_PROVIDER_UNAVAILABLE",
      "Dịch vụ đăng nhập đang gián đoạn. Vui lòng thử lại sau.",
    ],
    [404, "USER_NOT_FOUND", "Không tìm thấy tài khoản nhân viên."],
    [
      409,
      "IDEMPOTENCY_KEY_REUSED",
      "Yêu cầu này vừa được xử lý trước đó. Vui lòng kiểm tra lại danh sách.",
    ],
    [
      400,
      "VALIDATION_FAILED",
      "Thông tin nhập chưa hợp lệ. Vui lòng kiểm tra lại.",
    ],
  ]

  it("maps every error code from §4 to Vietnamese without leaking server text", () => {
    for (const [status, code, expected] of cases) {
      const actual = staffErrorMessage(makeApiError(status, code))
      expect(actual, code).toBe(expected)
      expect(actual).not.toContain("Raw English")
    }
  })
})

describe("Admin staff accounts page (/admin/staff)", () => {
  it("creates a staff account with exact body, never offers ADMIN, and reuses Idempotency-Key on retry", async () => {
    const user = userEvent.setup()
    const capturedBodies: unknown[] = []
    const capturedKeys: string[] = []
    let failOnce = true

    server.use(
      http.post("*/api/v1/admin/staff", async ({ request }) => {
        capturedBodies.push(await request.json())
        capturedKeys.push(request.headers.get("Idempotency-Key") ?? "")
        if (failOnce) {
          failOnce = false
          return HttpResponse.json(
            {
              timestamp: "2026-12-23T10:00:00Z",
              status: 503,
              error: "Service Unavailable",
              code: "IDENTITY_PROVIDER_UNAVAILABLE",
              message: "Keycloak down",
              path: "/api/v1/admin/staff",
              traceId: "t-idp",
            },
            { status: 503 }
          )
        }
        return HttpResponse.json(
          {
            userId: "99999999-0000-4000-8000-000000000001",
            email: "new.op@agricontract.vn",
            displayName: "Võ Thanh Tùng",
            role: "OPERATOR",
            enabled: true,
            authorizationExpiresAt: null,
            createdAt: "2026-12-23T11:00:00Z",
            lockedAt: null,
          },
          { status: 201 }
        )
      })
    )

    expect(creatableStaffRoles).toEqual(["OPERATOR", "ARBITRATOR", "INSPECTOR"])
    expect(creatableStaffRoles).not.toContain("ADMIN")

    renderRoutes("/admin/staff", ["ADMIN"])

    expect(await screen.findByText("Nguyễn Thị Hồng Nhung")).toBeTruthy()

    await user.click(screen.getByRole("button", { name: "Tạo tài khoản" }))

    const dialog = await screen.findByRole("dialog")
    expect(
      within(dialog).getByText(
        "Vai trò không đổi được sau khi tạo. Người dùng nhận email để tự đặt mật khẩu."
      )
    ).toBeTruthy()

    await user.type(within(dialog).getByLabelText(/Email/i), "new.op@agricontract.vn")
    await user.type(within(dialog).getByLabelText(/Tên hiển thị/i), "Võ Thanh Tùng")

    const submitButton = within(dialog).getByRole("button", {
      name: "Tạo tài khoản",
    })
    await user.click(submitButton)

    expect(
      await within(dialog).findByText(
        "Dịch vụ đăng nhập đang gián đoạn. Vui lòng thử lại sau."
      )
    ).toBeTruthy()

    // Retry sends identical Idempotency-Key and exact {email, displayName, role} body.
    await user.click(submitButton)

    expect(
      await screen.findByText(/Đã tạo tài khoản nhân viên: Võ Thanh Tùng/i)
    ).toBeTruthy()

    expect(capturedBodies).toHaveLength(2)
    expect(capturedBodies[0]).toEqual({
      email: "new.op@agricontract.vn",
      displayName: "Võ Thanh Tùng",
      role: "OPERATOR",
    })
    expect(capturedKeys[0]).toBeTruthy()
    expect(capturedKeys[1]).toBe(capturedKeys[0])
  })

  it("hides lock/unlock on the viewer's own ADMIN row and locks another staff account with reason", async () => {
    const user = userEvent.setup()
    let lockPayload: unknown = null
    let lockKey: string | null = null

    server.use(
      http.post("*/api/v1/admin/staff/:userId/lock", async ({ request, params }) => {
        lockPayload = await request.json()
        lockKey = request.headers.get("Idempotency-Key")
        return HttpResponse.json({
          userId: String(params.userId),
          email: "vanhanh1@agricontract.vn",
          displayName: "Nguyễn Thị Hồng Nhung",
          role: "OPERATOR",
          enabled: false,
          authorizationExpiresAt: null,
          createdAt: "2026-10-01T08:00:00Z",
          lockedAt: "2026-12-23T12:00:00Z",
        })
      })
    )

    renderRoutes("/admin/staff", ["ADMIN"], ADMIN_SELF_ID)

    expect(await screen.findByText("Nguyễn Thị Hồng Nhung")).toBeTruthy()

    // Switch to ADMIN role tab and confirm self row hides lock/unlock buttons.
    await user.click(screen.getByRole("tab", { name: "Quản trị viên" }))
    expect(await screen.findByText("Quản trị viên Chính")).toBeTruthy()
    expect(screen.getByText("Tài khoản của bạn")).toBeTruthy()
    // Only the other admin row should have Khoá / Mở khoá buttons.
    expect(screen.getAllByRole("button", { name: "Khoá" })).toHaveLength(1)

    // Switch back to OPERATOR and lock the first row.
    await user.click(screen.getByRole("tab", { name: "Điều phối viên" }))
    expect(await screen.findByText("Nguyễn Thị Hồng Nhung")).toBeTruthy()

    await user.click(screen.getAllByRole("button", { name: "Khoá" })[0]!)
    const dialog = await screen.findByRole("dialog")

    await user.type(
      within(dialog).getByLabelText(/Lý do khoá tài khoản/i),
      "Nhân sự đã chấm dứt hợp đồng lao động."
    )
    await user.click(
      within(dialog).getByRole("button", { name: "Khoá tài khoản" })
    )

    expect(
      await screen.findByText(/Đã khoá tài khoản: Nguyễn Thị Hồng Nhung/i)
    ).toBeTruthy()
    expect(screen.getByText(/Đã khoá lúc/i)).toBeTruthy()
    expect(lockPayload).toEqual({
      reason: "Nhân sự đã chấm dứt hợp đồng lao động.",
    })
    expect(lockKey).toBeTruthy()
  })
})

describe("Operator inspector licences page (/operations/inspectors)", () => {
  it("sends explicit null authorizationExpiresAt when no-expiry checkbox is checked", async () => {
    const user = userEvent.setup()
    let capturedRawBody: Record<string, unknown> | null = null
    let capturedKey: string | null = null

    server.use(
      http.put(
        `*/api/v1/admin/staff/${INSPECTOR_1_ID}/inspector-licence`,
        async ({ request }) => {
          capturedRawBody = (await request.json()) as Record<string, unknown>
          capturedKey = request.headers.get("Idempotency-Key")
          return HttpResponse.json({
            userId: INSPECTOR_1_ID,
            email: "giamdinh1@agricontract.vn",
            displayName: "Phạm Văn Hùng",
            role: "INSPECTOR",
            enabled: true,
            authorizationExpiresAt: null,
            createdAt: "2026-11-01T08:00:00Z",
            lockedAt: null,
          })
        }
      )
    )

    renderRoutes("/operations/inspectors", ["OPERATOR"])

    expect(await screen.findByText("Phạm Văn Hùng")).toBeTruthy()
    await user.click(
      screen.getAllByRole("button", { name: "Nhập hạn giấy phép" })[0]!
    )

    const dialog = await screen.findByRole("dialog")
    await user.click(
      within(dialog).getByRole("checkbox", {
        name: "Giấy phép không có thời hạn",
      })
    )
    await user.type(
      within(dialog).getByLabelText(/Lý do hoặc ghi chú/i),
      "Giấy phép hành nghề vô thời hạn."
    )
    await user.click(
      within(dialog).getByRole("button", { name: "Lưu hạn giấy phép" })
    )

    expect(
      await screen.findByText(/Hạn giấy phép đã lưu: Không có thời hạn/i)
    ).toBeTruthy()
    expect(capturedRawBody).toEqual({
      authorizationExpiresAt: null,
      reason: "Giấy phép hành nghề vô thời hạn.",
    })
    expect(Object.hasOwn(capturedRawBody!, "authorizationExpiresAt")).toBe(true)
    expect(capturedKey).toBeTruthy()
  })
})

describe("Route guards for Part B", () => {
  it("refuses ADMIN on /operations/inspectors", async () => {
    renderRoutes("/operations/inspectors", ["ADMIN"])
    expect(await screen.findByText("Bạn không xem được trang này")).toBeTruthy()
  })

  it("refuses OPERATOR on /admin/staff", async () => {
    renderRoutes("/admin/staff", ["OPERATOR"])
    expect(await screen.findByText("Bạn không xem được trang này")).toBeTruthy()
  })
})
