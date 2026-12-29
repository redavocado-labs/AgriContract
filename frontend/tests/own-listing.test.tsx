// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { MemoryRouter } from "react-router-dom"
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

import type { Listing } from "@/features/listings/api/listings"
import { ListingDetailView } from "@/features/listings/components/listing-detail-view"
import { MarketplacePage } from "@/routes/marketplace-page"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const MY_ORG = "aaaaaaaa-0000-4000-8000-000000000001"
const OTHER_ORG = "aaaaaaaa-0000-4000-8000-000000000002"
const OWN_BADGE = "Của tổ chức bạn"
const NOT_A_BUYER = "Chỉ bên mua mới có thể gửi đề nghị cho nguồn hàng này."

const listing = (n: number, sellerOrganizationId: string | null): Listing => ({
  listingId: `11111111-1111-4111-8111-00000000000${n}`,
  // A colleague's listing: the organization decides, not the account.
  sellerId: "00000000-0000-4000-8000-000000000009",
  sellerOrganizationId,
  productName: `Lô cà phê ${n}`,
  unitOfMeasure: "KG",
  offeredQuantity: 5000,
  quantityAvailable: 4000,
  minOrderQuantity: 1000,
  askingUnitPrice: "95000.00",
  status: "AVAILABLE",
  listingVersionToken: `v${n}`,
  commodity: "COFFEE",
  declaredQualitySpec: {
    commodity: "COFFEE",
    type: "ROBUSTA",
    moisturePercent: 12.5,
    foreignMatterPercent: 0.5,
    blackBrokenBeansPercent: 2,
  },
})

const myOrganization = {
  organizationId: MY_ORG,
  legalName: "Công ty Cà phê",
  taxCode: "0100000001",
  organizationType: "ENTERPRISE",
  tradingRole: "SELLER",
  status: "VERIFIED",
  legalRepresentativeName: null,
  isLegalRepresentative: true,
  myPermissions: ["TRADE"],
}

const organizationCalls = vi.fn()
const server = setupServer()

beforeAll(() => server.listen({ onUnhandledRequest: "bypass" }))
afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})
beforeEach(() => {
  organizationCalls.mockClear()
  server.use(
    http.get("*/api/v1/organizations/me", () => {
      organizationCalls()
      return HttpResponse.json(myOrganization)
    }),
    http.get("*/api/v1/listings", () =>
      HttpResponse.json({
        content: [
          { ...listing(1, MY_ORG), sellerReputation: null },
          { ...listing(2, OTHER_ORG), sellerReputation: null },
          { ...listing(3, null), sellerReputation: null },
        ],
        page: 0,
        totalPages: 1,
        totalElements: 3,
        reputationStatus: "AVAILABLE",
      })
    ),
    http.all("*/api/v1/*", () => HttpResponse.json([])),
    http.all("*/api/v1/*/*", () => new HttpResponse(null, { status: 404 }))
  )
})
afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderAs(role: AppRole, ui: React.ReactNode) {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000001",
    roles: [role],
    status: "ready",
  })
  render(
    <ToastProvider>
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <MemoryRouter>{ui}</MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

const detail = (organizationId: string | null) => (
  <ListingDetailView listing={listing(1, organizationId)} createEnabled />
)

describe("listings of the viewer's own organization", () => {
  it("marks only those on the marketplace", async () => {
    renderAs("SELLER", <MarketplacePage />)

    const badge = await screen.findByText(OWN_BADGE)
    expect(screen.getAllByText(OWN_BADGE)).toHaveLength(1)
    const card = badge.closest<HTMLElement>("[data-slot=listing-card]")!
    expect(within(card).getByText("Lô cà phê 1")).toBeTruthy()
    expect(screen.getByText("Lô cà phê 2")).toBeTruthy()
    expect(screen.getByText("Lô cà phê 3")).toBeTruthy()
  })

  it("shows the badge and no offer block on the detail page", async () => {
    renderAs("SELLER", detail(MY_ORG))
    expect(await screen.findByText(OWN_BADGE)).toBeTruthy()
    expect(screen.queryByText(NOT_A_BUYER)).toBeNull()
    expect(screen.queryByText("Gửi đề nghị")).toBeNull()
  })

  it.each([
    ["another organization", OTHER_ORG],
    ["no organization", null],
  ])("does not mark a listing of %s", async (_, organizationId) => {
    renderAs("SELLER", detail(organizationId))
    await waitFor(() => expect(organizationCalls).toHaveBeenCalled())
    expect(await screen.findByText(NOT_A_BUYER)).toBeTruthy()
    expect(screen.queryByText(OWN_BADGE)).toBeNull()
  })

  it("does not mark anything for a seller without an organization", async () => {
    server.use(
      http.get("*/api/v1/organizations/me", () => {
        organizationCalls()
        return new HttpResponse(null, { status: 404 })
      })
    )
    renderAs("SELLER", detail(null))
    await waitFor(() => expect(organizationCalls).toHaveBeenCalled())
    expect(await screen.findByText(NOT_A_BUYER)).toBeTruthy()
    expect(screen.queryByText(OWN_BADGE)).toBeNull()
  })

  it("does not ask for a buyer's organization", async () => {
    renderAs("BUYER", <MarketplacePage />)
    expect(await screen.findByText("Lô cà phê 1")).toBeTruthy()
    expect(screen.queryByText(OWN_BADGE)).toBeNull()
    expect(organizationCalls).not.toHaveBeenCalled()
  })
})
