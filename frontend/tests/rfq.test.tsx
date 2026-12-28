// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"

import { getRfqAvailableActions, type RfqResponse } from "@/features/rfq"
import { rfqHandlers, resetRfqMockStore } from "@/mocks/handlers/rfq"
import { RfqDetailPage } from "@/routes/rfq-detail-page"
import { RfqNewPage } from "@/routes/rfq-new-page"
import { RfqsPage } from "@/routes/rfqs-page"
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

const server = setupServer(
  ...rfqHandlers,
  http.get("*/api/v1/reference/provinces", () =>
    HttpResponse.json([
      { code: "DAK_LAK", name: "Đắk Lắk" },
      { code: "DAK_NONG", name: "Đắk Nông" },
      { code: "LAM_DONG", name: "Lâm Đồng" },
    ])
  )
)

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
  resetRfqMockStore()
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000001",
    roles: ["BUYER"],
    status: "ready",
  })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderAt(initialPath: string) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[initialPath]}>
          <Routes>
            <Route path="/workspace/rfq" element={<RfqsPage />} />
            <Route path="/workspace/rfq/:rfqId" element={<RfqDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

const baseRfq: RfqResponse = {
  rfqId: "71000000-0000-4000-8000-000000000001",
  buyerOrganizationId: "00000000-0000-4000-8000-000000000101",
  coffeeType: "ROBUSTA",
  maxMoisturePercent: 12.5,
  maxForeignMatterPercent: 0.5,
  maxBlackBrokenBeansPercent: 2,
  quantityKg: 20_000,
  priceCeiling: "120000.00",
  sourceProvinceCodes: ["DAK_LAK"],
  needByDate: "2026-12-25",
  requireEudrPass: true,
  expiresAt: null,
  note: null,
  status: "DRAFT",
  closeReason: null,
  version: 1,
  offeredQuantityKg: 0,
  signedQuantityKg: 0,
  overOffered: false,
  autoIntroductionEnabled: false,
  copiedFromRfqId: null,
  createdAt: "2026-12-01T00:00:00Z",
  publishedAt: null,
  updatedAt: null,
  closedAt: null,
}

describe("RFQ available actions (D130)", () => {
  it("allows full edits and publishing in DRAFT", () => {
    const actions = getRfqAvailableActions({ ...baseRfq, status: "DRAFT" })
    expect(actions).toEqual({
      canEdit: true,
      canChangeCoffeeType: true,
      canPublish: true,
      canClose: true,
      canCopy: true,
      canViewMatches: false,
    })
  })

  it("locks coffeeType and enables matches in OPEN", () => {
    const actions = getRfqAvailableActions({ ...baseRfq, status: "OPEN" })
    expect(actions.canEdit).toBe(true)
    expect(actions.canChangeCoffeeType).toBe(false)
    expect(actions.canPublish).toBe(false)
    expect(actions.canViewMatches).toBe(true)
  })

  it("is read-only in CLOSED but allows copying into a new DRAFT", () => {
    const actions = getRfqAvailableActions({ ...baseRfq, status: "CLOSED" })
    expect(actions.canEdit).toBe(false)
    expect(actions.canClose).toBe(false)
    expect(actions.canCopy).toBe(true)
    expect(actions.canViewMatches).toBe(true)
  })
})

describe("RFQ pages (MSW planned handlers)", () => {
  it("lists buyer RFQs on /workspace/rfq", async () => {
    renderAt("/workspace/rfq")
    expect(await screen.findByText(/Robusta · 20\.000 kg/)).toBeTruthy()
    expect(screen.getByText(/Arabica · 8\.000 kg/)).toBeTruthy()
  })

  it("renders scored 5-criteria match cards on an OPEN RFQ detail page", async () => {
    renderAt("/workspace/rfq/71000000-0000-4000-8000-000000000001")
    expect(
      await screen.findByText("Cà phê nhân xô Robusta sàn 18 Đắk Lắk")
    ).toBeTruthy()
    expect(screen.getByText(/Phù hợp 95,8 \/ 100/)).toBeTruthy()
    expect(screen.getAllByText("Đạt sàng lọc rừng").length).toBeGreaterThan(0)
    expect(screen.getAllByText("Gửi đề nghị").length).toBeGreaterThan(0)
  })
})

describe("RfqNewPage actions", () => {
  function openForm(publishStatus?: number) {
    const calls: string[] = []
    server.use(
      http.post("*/api/v1/rfqs", () => {
        calls.push("create")
      }),
      http.post("*/api/v1/rfqs/:id/publish", () => {
        calls.push("publish")
        if (publishStatus) return HttpResponse.json({ status: publishStatus }, { status: publishStatus })
      })
    )
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <ToastProvider>
          <MemoryRouter initialEntries={["/workspace/rfq/new"]}>
            <Routes>
              <Route path="/workspace/rfq/new" element={<RfqNewPage />} />
              <Route path="/workspace/rfq/:rfqId" element={<p>Trang chi tiết</p>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>
    )
    return calls
  }

  it("publishes from the primary button", async () => {
    const calls = openForm()
    const primary = await screen.findByRole("button", { name: "Tạo và đăng tìm nguồn ngay" })
    expect(primary.getAttribute("type")).toBe("submit")
    fireEvent.click(primary)
    expect(await screen.findByText("Trang chi tiết")).toBeTruthy()
    expect(calls).toEqual(["create", "publish"])
  })

  it("only saves from the draft button", async () => {
    const calls = openForm()
    fireEvent.click(await screen.findByRole("button", { name: "Lưu bản nháp" }))
    expect(await screen.findByText("Trang chi tiết")).toBeTruthy()
    expect(calls).toEqual(["create"])
  })

  it("opens the saved draft when publishing fails", async () => {
    const calls = openForm(500)
    fireEvent.click(await screen.findByRole("button", { name: "Tạo và đăng tìm nguồn ngay" }))
    expect(await screen.findByText("Trang chi tiết")).toBeTruthy()
    await waitFor(() => expect(screen.getAllByText(/chưa đăng được/).length).toBeGreaterThan(0))
    expect(calls.filter((call) => call === "create")).toHaveLength(1)
  })
})
