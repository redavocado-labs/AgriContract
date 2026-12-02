// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import { validatePurchaseListingRange } from "@/features/contracts/api/exports"
import { ContractExportsActions } from "@/features/contracts/components/contract-exports-actions"
import { offerDefaults, offerSchema } from "@/features/contracts/schemas/offer"
import { SellerCreditExportCard } from "@/features/reputation"
import { exportHandlers } from "@/mocks/handlers/exports"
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

const server = setupServer(...exportHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
  if (!URL.createObjectURL) {
    URL.createObjectURL = vi.fn(() => "blob:mock")
  }
  if (!URL.revokeObjectURL) {
    URL.revokeObjectURL = vi.fn()
  }
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderWithProviders(
  ui: React.ReactNode,
  roles: ("BUYER" | "SELLER")[]
) {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000001",
    roles,
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>{ui}</QueryClientProvider>
    </ToastProvider>
  )
}

describe("Wave 6 — D139 Offer Expiry & Exports", () => {
  it("validates offerValidityBusinessDays within 1–5 business days", () => {
    const base = {
      ...offerDefaults({ askingUnitPrice: "95000.00", minOrderQuantity: 1000 }),
      milestones: [
        {
          committedQuantity: 1000,
          expectedDeliveryDate: "2027-01-15",
          graceDays: 2,
        },
      ],
    }
    expect(offerSchema.safeParse({ ...base, offerValidityBusinessDays: 3 }).success).toBe(true)
    expect(offerSchema.safeParse({ ...base, offerValidityBusinessDays: 0 }).success).toBe(false)
    expect(offerSchema.safeParse({ ...base, offerValidityBusinessDays: 6 }).success).toBe(false)
  })

  it("validates 02/TNDN date range bounds (max 366 days)", () => {
    expect(validatePurchaseListingRange("2026-11-01", "2026-11-30")).toBeNull()
    expect(validatePurchaseListingRange("2026-12-01", "2026-11-01")).toContain(
      "lớn hơn hoặc bằng"
    )
    expect(validatePurchaseListingRange("2025-01-01", "2026-06-01")).toContain(
      "366 ngày"
    )
  })

  it("shows 02/TNDN export for BUYER and downloads PDF, hides it for SELLER", async () => {
    const user = userEvent.setup()
    const { unmount } = renderWithProviders(
      <ContractExportsActions role="BUYER" status="" />,
      ["BUYER"]
    )

    expect(screen.getByRole("button", { name: "Xuất CSV" })).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Bảng kê 02/TNDN" }))
    await user.click(screen.getByRole("button", { name: "Tải bảng kê" }))

    expect(
      await screen.findByText("Đã tải Bảng kê 02/TNDN (PDF)")
    ).toBeTruthy()

    unmount()
    renderWithProviders(
      <ContractExportsActions role="SELLER" status="" />,
      ["SELLER"]
    )
    expect(screen.getByRole("button", { name: "Xuất CSV" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Bảng kê 02/TNDN" })).toBeNull()
  })

  it("generates Seller Credit Export attestation and handles 409 diversity error", async () => {
    const user = userEvent.setup()
    renderWithProviders(<SellerCreditExportCard />, ["SELLER"])

    await user.click(screen.getByRole("button", { name: "Tạo bản xác nhận" }))
    expect(
      await screen.findByText("HTX Nông nghiệp Dịch vụ Cà phê Ea Tu")
    ).toBeTruthy()
    expect(screen.getByText(/13\/14 đợt/)).toBeTruthy()
    expect(screen.getByText(/không phải điểm tín dụng/i)).toBeTruthy()

    server.use(
      http.get("*/api/v1/reputation/me/credit-export", () =>
        HttpResponse.json(
          {
            timestamp: new Date().toISOString(),
            status: 409,
            error: "Conflict",
            code: "COUNTERPARTY_DIVERSITY_NOT_MET",
            message: "Too few counterparties",
            path: "/api/v1/reputation/me/credit-export",
            traceId: "mock-409",
          },
          { status: 409 }
        )
      )
    )

    await user.click(screen.getByRole("button", { name: "Tạo bản mới" }))
    expect(
      await screen.findByText(/Chưa đủ số lượng đối tác độc lập/)
    ).toBeTruthy()
  })
})
