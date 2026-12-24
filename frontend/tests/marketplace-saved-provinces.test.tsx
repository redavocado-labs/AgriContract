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

import { ProvinceSelect } from "@/features/listings"
import { MarketplacePage } from "@/routes/marketplace-page"
import { SavedListingsPage } from "@/routes/saved-listings-page"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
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

const LISTING_A = {
  listingId: "11111111-1111-4111-8111-111111111101",
  sellerId: "00000000-0000-4000-8000-000000000002",
  productName: "Cà phê Robusta Đắk Lắk",
  unitOfMeasure: "KG",
  offeredQuantity: 5000,
  quantityAvailable: 4000,
  minOrderQuantity: 1000,
  askingUnitPrice: "95000.00",
  status: "AVAILABLE",
  listingVersionToken: "v1-a",
  commodity: "COFFEE",
  regionText: "Buôn Ma Thuột, Đắk Lắk",
  declaredQualitySpec: {
    commodity: "COFFEE",
    type: "ROBUSTA",
    moisturePercent: 12.5,
    foreignMatterPercent: 0.5,
    blackBrokenBeansPercent: 2,
  },
  sellerReputation: { score: 91, locked: false },
}

const LISTING_CLOSED = {
  ...LISTING_A,
  listingId: "11111111-1111-4111-8111-111111111102",
  productName: "Cà phê Arabica Cầu Đất đã đóng",
  status: "CLOSED",
  quantityAvailable: 0,
  listingVersionToken: "v1-b",
}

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

function setAuth(authenticated: boolean, roles: AppRole[]) {
  useAuthStore.setState({
    authenticated,
    userId: authenticated ? "00000000-0000-4000-8000-000000000001" : undefined,
    roles,
    status: "ready",
  })
}

function renderWithQuery(ui: React.ReactNode, route = "/listings") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[route]}>{ui}</MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

function baseMarketplaceHandlers(savedList: (typeof LISTING_A)[] = []) {
  return [
    http.get("*/api/v1/users/me", () =>
      HttpResponse.json({
        userId: "00000000-0000-4000-8000-000000000001",
        fullName: "Công ty Rang Xay",
        email: "buyer@agricontract.vn",
        roles: ["BUYER"],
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
    http.get("*/api/v1/reference/provinces", () =>
      HttpResponse.json([
        { code: "DAK_LAK", name: "Đắk Lắk" },
        { code: "LAM_DONG", name: "Lâm Đồng" },
      ])
    ),
    http.get("*/api/v1/listings", () =>
      HttpResponse.json({
        content: [LISTING_A],
        page: 0,
        totalPages: 1,
        totalElements: 1,
        reputationStatus: "AVAILABLE",
      })
    ),
    http.get("*/api/v1/listings/saved", () =>
      HttpResponse.json({
        content: savedList,
        page: 0,
        totalPages: savedList.length > 0 ? 1 : 0,
        totalElements: savedList.length,
        reputationStatus: "AVAILABLE",
      })
    ),
  ]
}

describe("Part H — Marketplace save toggle, suggestions, and provinces", () => {
  it("toggles save optimistically for BUYER and rolls back cleanly on API failure", async () => {
    let putKey: string | null = null
    server.use(
      ...baseMarketplaceHandlers([]),
      http.put(
        `*/api/v1/listings/${LISTING_A.listingId}/saved`,
        ({ request }) => {
          putKey = request.headers.get("Idempotency-Key")
          return HttpResponse.json(
            {
              timestamp: "2026-12-24T05:00:00Z",
              status: 500,
              error: "Internal Server Error",
              code: "INTERNAL_ERROR",
              message: "Boom",
              path: `/api/v1/listings/${LISTING_A.listingId}/saved`,
              traceId: "t-500",
            },
            { status: 500 }
          )
        }
      )
    )

    setAuth(true, ["BUYER"])
    const user = userEvent.setup()
    renderWithQuery(
      <Routes>
        <Route path="/listings" element={<MarketplacePage />} />
      </Routes>
    )

    const saveBtn = await screen.findByRole("button", { name: "Lưu tin" })
    expect(saveBtn.getAttribute("aria-pressed")).toBe("false")
    expect(saveBtn.closest("a")).toBeNull()

    await user.click(saveBtn)

    // After failure, button rolls back to unsaved and shows error toast.
    await waitFor(() => {
      expect(putKey).toBeTruthy()
      expect(
        screen.getByRole("button", { name: "Lưu tin" }).getAttribute("aria-pressed")
      ).toBe("false")
    })
    expect(
      await screen.findByText(/Chưa cập nhật được trạng thái lưu tin/i)
    ).toBeTruthy()
  })

  it("hides save toggle for guests and SELLER users", async () => {
    server.use(...baseMarketplaceHandlers([]))

    setAuth(false, [])
    const { unmount } = renderWithQuery(
      <Routes>
        <Route path="/listings" element={<MarketplacePage />} />
      </Routes>
    )
    expect(await screen.findByText("Cà phê Robusta Đắk Lắk")).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Lưu tin|Bỏ lưu/i })).toBeNull()

    unmount()
    setAuth(true, ["SELLER"])
    renderWithQuery(
      <Routes>
        <Route path="/listings" element={<MarketplacePage />} />
      </Routes>
    )
    expect(await screen.findByText("Cà phê Robusta Đắk Lắk")).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Lưu tin|Bỏ lưu/i })).toBeNull()
  })

  it("loads debounced PRODUCT/REGION suggestions with keyboard navigation and never blocks search on failure", async () => {
    const searchQs: string[] = []
    let failSuggestions = false
    server.use(
      http.get("*/api/v1/listings", ({ request }) => {
        const q = new URL(request.url).searchParams.get("q") ?? ""
        searchQs.push(q)
        return HttpResponse.json({
          content: [LISTING_A],
          page: 0,
          totalPages: 1,
          totalElements: 1,
          reputationStatus: "AVAILABLE",
        })
      }),
      http.get("*/api/v1/listings/suggestions", () => {
        if (failSuggestions) {
          return HttpResponse.json({ code: "ERROR" }, { status: 503 })
        }
        return HttpResponse.json([
          { text: "Cà phê Robusta Đắk Lắk", kind: "PRODUCT" },
          { text: "Đắk Lắk", kind: "REGION" },
        ])
      }),
      ...baseMarketplaceHandlers([])
    )

    setAuth(false, [])
    const user = userEvent.setup()
    renderWithQuery(
      <Routes>
        <Route path="/listings" element={<MarketplacePage />} />
      </Routes>
    )

    const combobox = await screen.findByRole("combobox", {
      name: "Tìm kiếm nguồn hàng",
    })
    await user.type(combobox, "Đắk")

    const listbox = await screen.findByRole("listbox", {
      name: "Gợi ý tìm kiếm",
    })
    expect(
      within(listbox).getByRole("option", { name: /Cà phê Robusta Đắk Lắk/i })
    ).toBeTruthy()
    expect(within(listbox).getByText("Sản phẩm")).toBeTruthy()
    expect(within(listbox).getByText("Vùng trồng")).toBeTruthy()

    await user.keyboard("{ArrowDown}{ArrowDown}{Enter}")
    await waitFor(() => {
      expect((combobox as HTMLInputElement).value).toBe("Đắk Lắk")
      expect(searchQs).toContain("Đắk Lắk")
    })

    // Failed suggestion call does not block searching.
    failSuggestions = true
    await user.clear(combobox)
    await user.type(combobox, "Lâm Đồng")
    await waitFor(
      () => {
        expect(searchQs).toContain("Lâm Đồng")
      },
      { timeout: 1500 }
    )
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("shows error with retry (not an empty select) when listProvinces fails", async () => {
    let attempts = 0
    server.use(
      http.get("*/api/v1/reference/provinces", () => {
        attempts += 1
        if (attempts === 1) {
          return HttpResponse.json(
            { code: "UPSTREAM_UNAVAILABLE", message: "down" },
            { status: 503 }
          )
        }
        return HttpResponse.json([{ code: "DAK_LAK", name: "Đắk Lắk" }])
      })
    )

    const user = userEvent.setup()
    renderWithQuery(
      <ProvinceSelect
        id="test-province"
        label="Tỉnh khai báo"
        value="DAK_LAK"
        onChange={vi.fn()}
      />
    )

    expect(
      await screen.findByText("Không tải được danh sách tỉnh thành.")
    ).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Thử lại" }))

    await waitFor(() => {
      expect(screen.queryByText("Không tải được danh sách tỉnh thành.")).toBeNull()
      expect(screen.getByText("Đắk Lắk")).toBeTruthy()
    })
  })

  it("keeps closed listings visible with their status on /workspace/saved", async () => {
    server.use(...baseMarketplaceHandlers([LISTING_A, LISTING_CLOSED]))
    setAuth(true, ["BUYER"])

    renderWithQuery(
      <Routes>
        <Route path="/workspace/saved" element={<SavedListingsPage />} />
      </Routes>,
      "/workspace/saved"
    )

    expect(
      await screen.findByText("Cà phê Arabica Cầu Đất đã đóng")
    ).toBeTruthy()
    expect(screen.getByText("Đã đóng")).toBeTruthy()
    expect(screen.getAllByRole("button", { name: "Bỏ lưu" }).length).toBe(2)
  })
})
