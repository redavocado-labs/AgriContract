// @vitest-environment jsdom
import { readFileSync } from "node:fs"
import { resolve } from "node:path"
import { load } from "js-yaml"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { PlotReviewsPage } from "@/routes/plot-reviews-page"
import { ListingDetailPage } from "@/routes/listing-detail-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), catalog: vi.fn(), keys: 0 }))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => `key-${++stub.keys}`,
  apiClient: { get: stub.get, post: stub.post },
}))
vi.mock("@/features/listings/api/public-catalog", () => ({ readPublicCatalog: stub.catalog }))
vi.mock("@/routes/layouts/app-page-shell", () => ({
  AppPageShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))
vi.mock("@/routes/layouts/public-header", () => ({ PublicHeader: () => null }))
vi.mock("@/features/organization", () => ({
  useOrganizationPermissions: () => ({ canCreateOrSign: false, profile: { isFetching: false, isError: false } }),
  useMyOrganization: () => ({ data: undefined }),
}))

const REVIEW = "7b0e8f52-6f34-4b0e-9d0a-0d6f4c3f3a11"
const PLOT = "5b1e2c3d-4f5a-4b6c-8d7e-9f0a1b2c3d4e"
const OTHER = "6c2f3d4e-5a6b-4c7d-9e8f-0a1b2c3d4e5f"
const SELLER = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d"

const square = { type: "Polygon", coordinates: [[[108, 12.6], [108.01, 12.6], [108.01, 12.61], [108, 12.6]]] }
const item = {
  reviewId: REVIEW,
  registryEntryId: PLOT,
  sellerId: SELLER,
  householdLabel: "Hộ Lê Văn A",
  status: "OPEN",
  reasons: ["OVERLAP", "FOREST_RISK"],
  overlapPercent: 42.5,
  openedAt: "2026-11-29T03:00:00Z",
}
const detail = (status = "OPEN", history: unknown[] = []) => ({
  ...item,
  status,
  plot: { registryEntryId: PLOT, sellerId: SELLER, householdLabel: "Hộ Lê Văn A", geometryType: "POLYGON",
    geometry: square, areaHectares: 2.5 },
  overlappingPlots: [{ registryEntryId: OTHER, sellerId: "other", householdLabel: "Hộ Trần B",
    geometryType: "POLYGON", geometry: square, areaHectares: 1.2, overlapPercent: 42.5 }],
  geoRiskLevel: "HIGH_RISK",
  verificationLevel: "SELF_DECLARED",
  cadastralExtractFileId: null,
  fieldPhotoVerifiedAt: null,
  history,
})

function show(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route path="/operations/plot-reviews" element={<PlotReviewsPage />} />
            <Route path="/operations/plot-reviews/:reviewId" element={<PlotReviewsPage />} />
            <Route path="/listings/:id" element={<ListingDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

function serve(review: unknown) {
  stub.get.mockImplementation((url: string) =>
    Promise.resolve({
      data: url.endsWith("/plot-reviews")
        ? { content: [item], page: 0, size: 20, totalElements: 1, totalPages: 1 }
        : review,
    })
  )
}

beforeEach(() => {
  vi.clearAllMocks()
  stub.keys = 0
  useAuthStore.setState({ authenticated: true, userId: "operator-1", roles: ["OPERATOR"], status: "ready" })
})
afterEach(cleanup)

describe("UC12 plot review queue", () => {
  it("lists the open reviews and shows a review with both plots, the overlap and the evidence", async () => {
    serve(detail())
    show(`/operations/plot-reviews/${REVIEW}`)

    expect((await screen.findAllByText("Hộ Lê Văn A")).length).toBeGreaterThan(0)
    expect(stub.get).toHaveBeenCalledWith("/api/v1/admin/plot-reviews",
      expect.objectContaining({ params: { status: "OPEN,NEEDS_EVIDENCE", page: 0, size: 20 } }))
    const map = await screen.findByRole("img", { name: "Vị trí lô Hộ Lê Văn A và 1 lô của người bán khác" })
    expect(map.querySelectorAll("path.leaflet-interactive")).toHaveLength(2)
    expect(screen.getAllByText("Trùng lô với người bán khác").length).toBeGreaterThan(0)
    expect(screen.getByText("Rủi ro rừng cao")).toBeDefined()
    expect(screen.getByText("Hộ Trần B")).toBeDefined()
    expect(screen.getByText("Chưa nộp")).toBeDefined()
  })

  it("asks for a note before any decision", async () => {
    serve(detail())
    show(`/operations/plot-reviews/${REVIEW}`)

    await userEvent.click(await screen.findByRole("button", { name: "Chấp nhận" }))

    expect(await screen.findByRole("alert")).toHaveProperty("textContent",
      expect.stringContaining("Cần ghi chú"))
    expect(stub.post).not.toHaveBeenCalled()
  })

  it("retries a lost answer with the same Idempotency-Key, and a new decision gets a new key", async () => {
    serve(detail())
    stub.post
      .mockRejectedValueOnce(Object.assign(new Error("Network Error"), { isAxiosError: true }))
      .mockResolvedValueOnce({ data: detail("NEEDS_EVIDENCE", [{ decision: "REQUEST_EVIDENCE",
        note: "Nộp trích lục", operatorId: "operator-1", decidedAt: "2026-11-29T04:00:00Z" }]) })
    show(`/operations/plot-reviews/${REVIEW}`)

    await userEvent.type(await screen.findByLabelText(/Ghi chú cho quyết định/), "Nộp trích lục")
    const ask = screen.getByRole("button", { name: "Yêu cầu bổ sung bằng chứng" })
    await userEvent.click(ask)
    await screen.findByRole("alert")
    await userEvent.click(screen.getByRole("button", { name: "Yêu cầu bổ sung bằng chứng" }))

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(2))
    const [first, second] = stub.post.mock.calls
    expect(first[0]).toBe(`/api/v1/admin/plot-reviews/${REVIEW}/decision`)
    expect(first[1]).toEqual({ decision: "REQUEST_EVIDENCE", note: "Nộp trích lục" })
    expect(second[2].headers["Idempotency-Key"]).toBe(first[2].headers["Idempotency-Key"])
    expect(await screen.findByText("Nộp trích lục")).toBeDefined()
  })

  it("shows a closed review without decision buttons", async () => {
    serve(detail("ACCEPTED"))
    show(`/operations/plot-reviews/${REVIEW}`)

    expect(await screen.findByText("Hồ sơ đã được kết luận.")).toBeDefined()
    expect(screen.queryByRole("button", { name: "Chấp nhận" })).toBeNull()
  })

  it("explains a 403 instead of an empty queue", async () => {
    stub.get.mockRejectedValue({ isAxiosError: true, response: { status: 403, data: { status: 403, code: "FORBIDDEN",
      message: "Forbidden" } } })
    show("/operations/plot-reviews")

    expect(await screen.findByText("Bạn không có quyền xem hàng chờ xem xét lô")).toBeDefined()
  })
})

describe("plots on the listing detail page (D104)", () => {
  it("shows each plot's area and labels next to the offer", async () => {
    stub.catalog.mockResolvedValue({
      listingId: REVIEW, sellerId: SELLER, productName: "Cà phê Robusta", unitOfMeasure: "KG",
      offeredQuantity: 30000, askingUnitPrice: "90000.00", status: "ACTIVE", listingVersionToken: "v1",
      plots: [
        { registryEntryId: PLOT, householdLabel: "Hộ Lê Văn A", geometryType: "POLYGON", areaHectares: 2,
          verificationLevel: "SELF_DECLARED", geoRiskLevel: "HIGH_RISK", fieldPhotoVerified: false,
          reviewOutcome: "RISK_CONFIRMED" },
        { registryEntryId: OTHER, householdLabel: "Hộ Trần B", geometryType: "POINT", areaHectares: 1.5,
          verificationLevel: "CADASTRAL_BACKED", geoRiskLevel: null, fieldPhotoVerified: false,
          reviewOutcome: null },
      ],
    })
    show(`/listings/${REVIEW}`)

    expect(await screen.findByText(/2 lô, tổng diện tích khai báo 3,5 ha/)).toBeDefined()
    expect(screen.getByText("Điều phối viên đã xác nhận rủi ro")).toBeDefined()
    expect(screen.getByText("Có trích lục địa chính")).toBeDefined()
    expect(screen.getByText("Chưa đánh giá rủi ro rừng")).toBeDefined()
  })
})

describe("frozen UC12 contract", () => {
  // jsdom gives import.meta.url no file: scheme; tests run from the frontend folder
  const api = load(readFileSync(
    resolve(process.cwd(), "../contracts/events/supplementary-services-api.yaml"), "utf8")) as {
    components: { schemas: Record<string, { required?: string[]; enum?: unknown[] }> }
  }
  const schemas = api.components.schemas

  it("reads every field the contract requires, with the same enums", async () => {
    const { plotReviewItemSchema, plotReviewStatuses, plotReviewReasons, plotReviewDecisions } =
      await import("@/features/plots/api/plot-reviews")
    // PlotReviewItem is allOf PlotReviewItemFields (#757), whose required list is the item's
    expect(Object.keys(plotReviewItemSchema.shape).sort()).toEqual([...schemas.PlotReviewItemFields.required!].sort())
    expect([...plotReviewStatuses]).toEqual(schemas.PlotReviewStatus.enum)
    expect([...plotReviewReasons]).toEqual(schemas.PlotReviewReason.enum)
    const decision = (api as unknown as { paths: Record<string, { post: { requestBody: { content: {
      "application/json": { schema: { properties: { decision: { enum: string[] } } } } } } } }> })
      .paths["/api/v1/admin/plot-reviews/{reviewId}/decision"].post.requestBody.content["application/json"]
    expect([...plotReviewDecisions]).toEqual(decision.schema.properties.decision.enum)
  })
})
