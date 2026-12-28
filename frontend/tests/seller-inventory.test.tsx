// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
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

import { AddPlotModal } from "@/features/seller-catalog/components/add-plot-modal"
import { MyCategoryProposalsCard } from "@/features/seller-catalog/components/my-category-proposals-card"
import { PlotFilesSection } from "@/features/seller-catalog/components/plot-files-section"
import { availableSellerListingActions } from "@/features/seller-catalog/lib/available-actions"
import { kmlReasonLabel } from "@/features/seller-catalog/lib/kml-reasons"
import { SellerListingsPage } from "@/routes/seller-listings-page"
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

vi.mock("@/features/plots", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/features/plots")>()
  return {
    ...actual,
    PlotMap: ({ plot, caption }: { plot: { householdLabel: string }; caption?: string }) => (
      <div data-testid="mock-plot-map">
        <span>{plot.householdLabel}</span>
        {caption ? <span>{caption}</span> : null}
      </div>
    ),
  }
})

const server = setupServer()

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

function renderWrapped(ui: React.ReactNode, route = "/seller/listings") {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000002",
    roles: ["SELLER"],
    status: "ready",
  })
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

function mockShell() {
  return [
    http.get("*/api/v1/users/me", () =>
      HttpResponse.json({
        userId: "00000000-0000-4000-8000-000000000002",
        fullName: "HTX Cà phê Ea Tu",
        email: "seller@agricontract.vn",
        roles: ["SELLER"],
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

describe("Part I — Seller inventory (close/reopen, category proposals, plot files, KML preview)", () => {
  it("computes actions per listing state and forbids all mutations on suspended listings", () => {
    expect(
      availableSellerListingActions({
        status: "AVAILABLE",
        suspended: false,
        closeReason: null,
        quantityAvailable: 1000,
      })
    ).toEqual({ canClose: true, canReopen: false, canEdit: true })

    expect(
      availableSellerListingActions({
        status: "CLOSED",
        suspended: false,
        closeReason: "SELLER_CLOSED",
        quantityAvailable: 1000,
      })
    ).toEqual({ canClose: false, canReopen: true, canEdit: true })

    expect(
      availableSellerListingActions({
        status: "CLOSED",
        suspended: false,
        closeReason: "SELLER_CLOSED",
        quantityAvailable: 0,
      })
    ).toEqual({ canClose: false, canReopen: false, canEdit: true })

    expect(
      availableSellerListingActions({
        status: "AVAILABLE",
        suspended: true,
        closeReason: null,
        quantityAvailable: 1000,
      })
    ).toEqual({ canClose: false, canReopen: false, canEdit: false })
  })

  it("handles close dialog copy, suspended badge + reason, and refetches on LISTING_STATE_CONFLICT", async () => {
    let listCalls = 0
    let closeKey: string | null = null

    server.use(
      ...mockShell(),
      http.get("*/api/v1/listings/seller", () => {
        listCalls += 1
        return HttpResponse.json({
          content: [
            {
              listingId: "l-open",
              sellerId: "00000000-0000-4000-8000-000000000002",
              productId: "p-1",
              productName: "Robusta đang mở",
              unitOfMeasure: "KG",
              offeredQuantity: 5000,
              quantityAvailable: 3000,
              minOrderQuantity: 500,
              askingUnitPrice: "95000.00",
              status: "AVAILABLE",
              listingVersionToken: "v1",
              registryEntryIds: ["plot-1"],
              suspended: false,
            },
            {
              listingId: "l-closed",
              sellerId: "00000000-0000-4000-8000-000000000002",
              productId: "p-2",
              productName: "Arabica đã đóng",
              unitOfMeasure: "KG",
              offeredQuantity: 3000,
              quantityAvailable: 1500,
              minOrderQuantity: 500,
              askingUnitPrice: "130000.00",
              status: "CLOSED",
              closeReason: "SELLER_CLOSED",
              listingVersionToken: "v2",
              registryEntryIds: ["plot-1"],
              suspended: false,
            },
            {
              listingId: "l-suspended",
              sellerId: "00000000-0000-4000-8000-000000000002",
              productId: "p-3",
              productName: "Robusta bị tạm ẩn",
              unitOfMeasure: "KG",
              offeredQuantity: 2000,
              quantityAvailable: 2000,
              minOrderQuantity: 500,
              askingUnitPrice: "90000.00",
              status: "AVAILABLE",
              listingVersionToken: "v3",
              registryEntryIds: ["plot-1"],
              suspended: true,
              suspendedReason: "Cần bổ sung hồ sơ chất lượng",
            },
          ],
          page: 0,
          totalPages: 1,
          totalElements: 3,
        })
      }),
      http.post("*/api/v1/listings/l-open/close", ({ request }) => {
        closeKey = request.headers.get("Idempotency-Key")
        return HttpResponse.json(
          {
            timestamp: "2026-12-24T05:00:00Z",
            status: 409,
            error: "Conflict",
            code: "LISTING_STATE_CONFLICT",
            message: "Conflict",
            path: "/api/v1/listings/l-open/close",
            traceId: "t-409",
          },
          { status: 409 }
        )
      })
    )

    const user = userEvent.setup()
    renderWrapped(
      <Routes>
        <Route path="/seller/listings" element={<SellerListingsPage />} />
      </Routes>
    )

    expect(await screen.findByText("Robusta đang mở")).toBeTruthy()
    expect(screen.getByText("Tin bán đang bị tạm ẩn")).toBeTruthy()
    expect(screen.getByText(/Cần bổ sung hồ sơ chất lượng/)).toBeTruthy()
    // Exactly 1 close button (open) and 1 reopen button (closed), none for suspended
    expect(screen.getAllByRole("button", { name: "Đóng tin bán" }).length).toBe(1)
    expect(
      screen.getAllByRole("button", { name: "Mở lại tin bán" }).length
    ).toBe(1)

    await user.click(screen.getByRole("button", { name: "Đóng tin bán" }))
    expect(
      await screen.findByText(
        "Ngừng nhận đề nghị mới. Đề nghị và hợp đồng đang có không bị ảnh hưởng."
      )
    ).toBeTruthy()

    const beforeCalls = listCalls
    await user.click(screen.getByRole("button", { name: "Xác nhận đóng tin" }))

    expect(
      await screen.findByText(/Trạng thái tin bán vừa thay đổi/i)
    ).toBeTruthy()
    expect(closeKey).toBeTruthy()
    await waitFor(() => {
      expect(listCalls).toBeGreaterThan(beforeCalls)
    })
  })

  it("displays seller's own category proposals with status and rejection reason", async () => {
    server.use(
      http.get("*/api/v1/categories/mine", () =>
        HttpResponse.json([
          {
            categoryId: "c-1",
            name: "Arabica mật ong",
            status: "PENDING",
            rejectionReason: null,
            proposedBy: "u-2",
            commodity: null,
          },
          {
            categoryId: "c-2",
            name: "Tiêu đen Đắk Nông",
            status: "REJECTED",
            rejectionReason: "Chỉ hỗ trợ cà phê",
            proposedBy: "u-2",
            commodity: null,
          },
        ])
      )
    )

    renderWrapped(<MyCategoryProposalsCard />)

    expect(await screen.findByText("Arabica mật ong")).toBeTruthy()
    expect(screen.getByText("Chờ duyệt")).toBeTruthy()
    expect(screen.getByText("Tiêu đen Đắk Nông")).toBeTruthy()
    expect(screen.getByText("Bị từ chối")).toBeTruthy()
    expect(screen.getByText("Lý do từ chối: Chỉ hỗ trợ cà phê")).toBeTruthy()
  })

  it("downloads plot files through apiClient (no bare link) and maps FILE_NOT_READY, FILE_REJECTED, and 503", async () => {
    const encoder = new TextEncoder()
    server.use(
      http.get("*/api/v1/plots/plot-1/files", () =>
        HttpResponse.json([
          {
            fileId: "f-processing",
            kind: "CADASTRAL_EXTRACT",
            contentType: "application/pdf",
            status: "PROCESSING",
            uploadedAt: "2026-12-23T08:00:00Z",
          },
          {
            fileId: "f-rejected",
            kind: "FIELD_PHOTO",
            contentType: "image/jpeg",
            status: "FAILED",
            uploadedAt: "2026-12-22T08:00:00Z",
          },
          {
            fileId: "f-503",
            kind: "CADASTRAL_EXTRACT",
            contentType: "application/pdf",
            status: "READY",
            uploadedAt: "2026-12-21T08:00:00Z",
          },
        ])
      ),
      http.get("*/api/v1/plots/plot-1/files/f-processing", () =>
        new HttpResponse(
          encoder.encode(
            JSON.stringify({
              status: 409,
              code: "FILE_NOT_READY",
              message: "scanning",
            })
          ),
          { status: 409, headers: { "Content-Type": "application/json" } }
        )
      ),
      http.get("*/api/v1/plots/plot-1/files/f-rejected", () =>
        new HttpResponse(
          encoder.encode(
            JSON.stringify({
              status: 409,
              code: "FILE_REJECTED",
              message: "infected",
            })
          ),
          { status: 409, headers: { "Content-Type": "application/json" } }
        )
      ),
      http.get("*/api/v1/plots/plot-1/files/f-503", () =>
        new HttpResponse(
          encoder.encode(
            JSON.stringify({
              status: 503,
              code: "SERVICE_UNAVAILABLE",
              message: "down",
            })
          ),
          { status: 503, headers: { "Content-Type": "application/json" } }
        )
      )
    )

    const user = userEvent.setup()
    renderWrapped(<PlotFilesSection registryEntryId="plot-1" />)

    const buttons = await screen.findAllByRole("button", { name: /Tải xuống/i })
    expect(buttons.length).toBe(3)
    // Never a bare <a href="/api/...">
    expect(document.querySelector('a[href*="/api/"]')).toBeNull()

    await user.click(buttons[0]!)
    expect(
      await screen.findByText("Tệp đang được kiểm tra an toàn.")
    ).toBeTruthy()

    await user.click(buttons[1]!)
    expect(
      await screen.findByText("Tệp không qua kiểm tra an toàn.")
    ).toBeTruthy()

    await user.click(buttons[2]!)
    expect(
      await screen.findByText("Hệ thống lưu trữ tệp tạm bận. Vui lòng thử lại.")
    ).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thử lại" })).toBeTruthy()
  })

  it("never shows a backend KML reason in English", () => {
    const fallback = kmlReasonLabel("Something new from the server")
    for (const reason of [
      "PLOT_LABEL_EXISTS",
      "Placemark has no <name>; it is used as the household label",
      "LineString is not supported; use one Point or Polygon",
      "Point placemark needs its area in ExtendedData area_ha or dien_tich",
      "ExtendedData area_ha is not a number: abc",
      "Polygon area 900.0000 ha is above 500 ha for one household plot; check the coordinates",
      "A polygon ring must be closed (first coordinate = last)",
      "Coordinate (12.8, 108.0) is outside Viet Nam (longitude, latitude order)",
      "Bad coordinate 'x': not a number",
    ]) {
      expect(kmlReasonLabel(reason), reason).not.toBe(fallback)
    }
    expect(fallback).toContain("kiểm tra lại trong tệp KML")
  })

  it("retries a lost import with the same key and refuses a second confirm after a partial save", async () => {
    const keys: (string | null)[] = []
    server.use(
      http.get("*/api/v1/reference/provinces", () =>
        HttpResponse.json([{ code: "DAK_LAK", name: "Đắk Lắk" }])
      ),
      http.post("*/api/v1/plots/import-preview", () =>
        HttpResponse.json({
          plots: [
            {
              placemark: "Hộ A",
              ok: true,
              reason: null,
              geoJson: null,
              areaHectares: 1,
            },
          ],
        })
      ),
      http.post("*/api/v1/plots", ({ request }) => {
        keys.push(request.headers.get("Idempotency-Key"))
        return keys.length === 1
          ? HttpResponse.json({ code: "INTERNAL_ERROR" }, { status: 500 })
          : HttpResponse.json(
              {
                created: [],
                updated: [],
                rejected: [{ placemark: "Hộ A", reason: "PLOT_LABEL_EXISTS" }],
              },
              { status: 201 }
            )
      })
    )
    const user = userEvent.setup()
    renderWrapped(<AddPlotModal open onClose={vi.fn()} />)
    fireEvent.change(await screen.findByLabelText(/Tệp ranh giới KML/i), {
      target: { files: [new File(["<kml/>"], "a.kml")] },
    })
    await user.click(screen.getByRole("button", { name: "Xem trước ranh giới" }))
    const confirm = { name: "Xác nhận nhập lô đất" }
    await user.click(await screen.findByRole("button", confirm))
    await screen.findByRole("alert")
    await user.click(screen.getByRole("button", confirm))

    expect(await screen.findByText(/Bạn đã có lô đất mang tên hộ này/)).toBeTruthy()
    expect(keys).toHaveLength(2)
    expect(keys[0]).toBeTruthy()
    expect(keys[1]).toBe(keys[0])
    expect(screen.queryByRole("button", confirm)).toBeNull()
  })

  it("previews KML via previewPlotImport with XML Content-Type and does not register plots until confirmed", async () => {
    let previewContentType: string | null = null
    let previewProvince: string | null = null
    let previewBody = ""
    let registerCalls = 0
    let previewMode: "invalid" | "valid" = "invalid"

    server.use(
      http.get("*/api/v1/reference/provinces", () =>
        HttpResponse.json([{ code: "DAK_LAK", name: "Đắk Lắk" }])
      ),
      http.post("*/api/v1/plots/import-preview", async ({ request }) => {
        previewContentType = request.headers.get("Content-Type")
        previewProvince = new URL(request.url).searchParams.get(
          "declaredProvince"
        )
        previewBody = await request.text()
        if (previewMode === "invalid") {
          return HttpResponse.json({
            plots: [
              {
                placemark: "Hộ lỗi",
                ok: false,
                reason: "Invalid polygon: Self-intersection",
                geoJson: null,
                areaHectares: null,
              },
            ],
          })
        }
        return HttpResponse.json({
          plots: [
            {
              placemark: "Hộ Y Blưk Niê",
              ok: true,
              reason: null,
              geoJson: {
                type: "Polygon",
                coordinates: [
                  [
                    [108.07, 12.82],
                    [108.08, 12.82],
                    [108.08, 12.83],
                    [108.07, 12.82],
                  ],
                ],
              },
              areaHectares: 2.4,
            },
          ],
        })
      }),
      http.post("*/api/v1/plots", () => {
        registerCalls += 1
        return HttpResponse.json(
          { created: [], updated: [], rejected: [] },
          { status: 201 }
        )
      })
    )

    const user = userEvent.setup()
    renderWrapped(<AddPlotModal open onClose={vi.fn()} />)

    const fileInput = await screen.findByLabelText(/Tệp ranh giới KML/i)
    const badFile = new File(["<kml>bad</kml>"], "bad.kml", {
      type: "application/vnd.google-earth.kml+xml",
    })
    fireEvent.change(fileInput, { target: { files: [badFile] } })

    await user.click(
      screen.getByRole("button", { name: "Xem trước ranh giới" })
    )

    expect(await screen.findByText(kmlReasonLabel("Invalid polygon: Self-intersection"))).toBeTruthy()
    expect(screen.queryByText(/Invalid polygon/)).toBeNull()
    expect(previewContentType).toContain("application/vnd.google-earth.kml+xml")
    expect(previewProvince).toBe("DAK_LAK")
    expect(previewBody).toBe("<kml>bad</kml>")
    // Nothing saved before confirmation, and confirm disabled when 0 valid plots
    expect(registerCalls).toBe(0)
    const confirmBtn = screen.getByRole("button", {
      name: "Xác nhận nhập lô đất",
    })
    expect((confirmBtn as HTMLButtonElement).disabled).toBe(true)

    // Now upload a valid file, preview it, verify map renders, still 0 register calls until confirm
    previewMode = "valid"
    const goodFile = new File(["<kml>good</kml>"], "good.kml", {
      type: "application/vnd.google-earth.kml+xml",
    })
    fireEvent.change(fileInput, { target: { files: [goodFile] } })
    await user.click(
      screen.getByRole("button", { name: "Xem trước ranh giới" })
    )

    expect(await screen.findByTestId("mock-plot-map")).toBeTruthy()
    expect(registerCalls).toBe(0)

    await user.click(
      screen.getByRole("button", { name: "Xác nhận nhập lô đất" })
    )
    await waitFor(() => {
      expect(registerCalls).toBe(1)
    })
  })
})
