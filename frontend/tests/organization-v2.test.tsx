// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"

import { getOrgReviewActions, type OrgReview } from "@/features/organization"
import {
  organizationHandlers,
  resetOrganizationMockStore,
} from "@/mocks/handlers/organizations"
import { OperatorOrganizationsPage } from "@/routes/operator-organizations-page"
import { OrganizationTeamPage } from "@/routes/organization-team-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.mock("@/routes/layouts/app-page-shell", () => ({
  AppPageShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(...organizationHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  resetOrganizationMockStore()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderRoute(path: string, role: "BUYER" | "OPERATOR", userId: string) {
  useAuthStore.setState({
    authenticated: true,
    userId,
    roles: [role],
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route
              path="/workspace/organization"
              element={<OrganizationTeamPage />}
            />
            <Route
              path="/operations/organizations"
              element={<OperatorOrganizationsPage />}
            />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

const sampleReview: OrgReview = {
  reviewId: "63000000-0000-4000-8000-000000000002",
  kind: "AUTHORIZATION",
  stage: "WAITING_CHECKER",
  taxCode: "0316892451",
  existingOrganizationId: null,
  applicantUserId: null,
  submission: null,
  documentIds: [],
  taxVerification: null,
  anomalySignals: [],
  makerOperatorId: "op-maker",
  proposal: null,
  checkerOperatorId: null,
  createdAt: "2026-12-01T00:00:00Z",
  decidedAt: null,
}

describe("2-Operator maker-checker rules (D132)", () => {
  it("blocks the maker operator from approving their own proposal", () => {
    const actions = getOrgReviewActions(sampleReview, "op-maker")
    expect(actions.canApprove).toBe(false)
    expect(actions.blockedSameOperator).toBe(true)
  })

  it("allows a different operator to approve step 2", () => {
    const actions = getOrgReviewActions(sampleReview, "op-checker")
    expect(actions.canApprove).toBe(true)
    expect(actions.blockedSameOperator).toBe(false)
  })
})

describe("Organization & Casso pages (MSW planned handlers)", () => {
  it("renders org members, read-only tax verification (no free search for verified org), and sends an invitation", async () => {
    renderRoute(
      "/workspace/organization",
      "BUYER",
      "00000000-0000-4000-8000-000000000001"
    )
    expect(
      await screen.findByText("Công ty TNHH Xuất khẩu Cà phê Tây Nguyên")
    ).toBeTruthy()
    expect(await screen.findByText("Trần Thị Minh Thu")).toBeTruthy()
    expect(screen.getByText("Đối chiếu sổ thuế")).toBeTruthy()
    expect(screen.getByText("Đang hoạt động")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Tra cứu MST" })).toBeNull()

    const emailInput = screen.getByLabelText(/Email người được mời/)
    await userEvent.type(emailInput, "moi@taynguyencoffee.vn")
    await userEvent.click(screen.getByRole("button", { name: "Gửi lời mời" }))
    expect(await screen.findByText("moi@taynguyencoffee.vn")).toBeTruthy()
  })

  it("renders operator 2-step review queue with tax recheck and manual lookup", async () => {
    renderRoute("/operations/organizations", "OPERATOR", "op-checker-2")
    expect(
      await screen.findByText("HỢP TÁC XÃ NÔNG NGHIỆP CÀ PHÊ BUÔN HỒ")
    ).toBeTruthy()
    expect(
      screen.getByRole("button", { name: "Phê duyệt đề xuất (Bước 2)" })
    ).toBeTruthy()
    expect(
      screen.getByText("Quá hạn 30 ngày — cần tra lại")
    ).toBeTruthy()

    const recheckButtons = screen.getAllByRole("button", {
      name: /Tra lại MST/,
    })
    await userEvent.click(recheckButtons[1]!)
    expect(
      await screen.findByText(/Đã tra lại MST 0316892451/)
    ).toBeTruthy()

    const manualButtons = screen.getAllByRole("button", {
      name: "Ghi kết quả tra tay",
    })
    await userEvent.click(manualButtons[0]!)
    const refInput = screen.getByLabelText(/Link hoặc mã tra cứu/)
    await userEvent.type(refInput, "https://tracuunnt.gdt.gov.vn/check-001")
    await userEvent.click(
      screen.getByRole("button", { name: "Lưu kết quả tra tay" })
    )
    expect(
      await screen.findByText(/Vận hành viên tra tay trên cổng chính thức/)
    ).toBeTruthy()
  })

  it("loads a page of reviews that contains a PROFILE_CHANGE", async () => {
    server.use(
      http.get("*/api/v1/admin/organizations/reviews", () =>
        HttpResponse.json({
          content: [
            { ...sampleReview, kind: "APPLICATION" },
            {
              ...sampleReview,
              reviewId: "63000000-0000-4000-8000-000000000009",
              kind: "PROFILE_CHANGE",
              taxCode: "0312345678",
            },
          ],
          page: 0,
          size: 20,
          totalElements: 2,
          totalPages: 1,
        })
      )
    )
    renderRoute("/operations/organizations", "OPERATOR", "op-checker-2")

    expect(
      await screen.findByText("Đổi thông tin tổ chức — MST 0312345678")
    ).toBeTruthy()
    expect(
      screen.getByText("Đăng ký tổ chức mới — MST 0316892451")
    ).toBeTruthy()
  })
})
