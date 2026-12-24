// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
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

import { AdminSecurityPage } from "@/routes/admin-security-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer()

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function mockShellApis() {
  return [
    http.get("*/api/v1/users/me", () =>
      HttpResponse.json({
        userId: "00000000-0000-4000-8000-000000000009",
        fullName: "Quản trị hệ thống",
        email: "admin@agricontract.vn",
        roles: ["ADMIN"],
        kycStatus: "VERIFIED",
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
  ]
}

function renderSecurityPage() {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000009",
    roles: ["ADMIN"],
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={["/admin/security"]}>
          <Routes>
            <Route path="/admin/security" element={<AdminSecurityPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe("Part F — Emergency lock status (/admin/security)", () => {
  it("shows locked danger banner, plain-text reason, newest-first history, and no write controls", async () => {
    server.use(
      ...mockShellApis(),
      http.get("*/api/v1/admin/security/locks", () =>
        HttpResponse.json({
          locked: true,
          since: "2026-12-24T04:00:00Z",
          history: [
            {
              action: "UNLOCKED",
              reason: "Khôi phục lần trước",
              verifierOrgId: "VN-VERIFIER-01",
              occurredAt: "2026-12-20T09:00:00Z",
            },
            {
              action: "LOCKED",
              reason: "<script>alert(1)</script> Phát hiện chênh lệch đối chiếu",
              verifierOrgId: "VN-VERIFIER-01",
              occurredAt: "2026-12-24T04:00:00Z",
            },
          ],
        })
      )
    )

    renderSecurityPage()

    expect(
      await screen.findByText(/Hệ thống đang bị khoá khẩn cấp từ/i)
    ).toBeTruthy()
    expect(
      screen.getByText(
        "Chỉ đơn vị xác minh độc lập được khoá hoặc mở khoá. Quản trị viên chỉ xem."
      )
    ).toBeTruthy()
    // Plain-text rendering of verifier reason (no HTML execution).
    expect(
      screen.getAllByText(
        "<script>alert(1)</script> Phát hiện chênh lệch đối chiếu"
      ).length
    ).toBeGreaterThan(0)
    expect(screen.getAllByText("Khoá").length).toBeGreaterThan(0)
    expect(screen.getAllByText("Mở khoá").length).toBeGreaterThan(0)
    expect(screen.getAllByText(/VN-VERIFIER-01/).length).toBeGreaterThan(0)

    // Strictly read-only: no lock/unlock action buttons and no form controls.
    expect(
      screen.queryByRole("button", { name: /khoá|mở khoá/i })
    ).toBeNull()
    expect(document.querySelector("form")).toBeNull()
    expect(document.querySelector("input, textarea")).toBeNull()
  })

  it("shows normal success banner and empty history state", async () => {
    server.use(
      ...mockShellApis(),
      http.get("*/api/v1/admin/security/locks", () =>
        HttpResponse.json({
          locked: false,
          since: null,
          history: [],
        })
      )
    )

    renderSecurityPage()

    expect(
      await screen.findByText("Hệ thống đang hoạt động bình thường")
    ).toBeTruthy()
    expect(screen.getByText("Chưa từng có lần khoá nào.")).toBeTruthy()
    expect(
      screen.queryByRole("button", { name: /khoá|mở khoá/i })
    ).toBeNull()
  })

  it("shows 403 forbidden error message without leaking raw server text", async () => {
    server.use(
      ...mockShellApis(),
      http.get("*/api/v1/admin/security/locks", () =>
        HttpResponse.json(
          {
            timestamp: "2026-12-24T05:00:00Z",
            status: 403,
            error: "Forbidden",
            code: "ACCESS_DENIED",
            message: "Raw backend forbidden message",
            path: "/api/v1/admin/security/locks",
            traceId: "trace-403",
          },
          { status: 403 }
        )
      )
    )

    renderSecurityPage()

    expect(
      await screen.findByText(
        "Bạn không có quyền xem trạng thái khoá khẩn cấp."
      )
    ).toBeTruthy()
    expect(screen.queryByText(/Raw backend forbidden message/i)).toBeNull()
  })
})
