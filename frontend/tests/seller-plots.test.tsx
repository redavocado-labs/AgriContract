// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError } from "axios"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { catalogErrorMessage, plotFileContentType } from "@/features/seller-catalog/api/catalog"
import { SellerPlotDetailPage } from "@/routes/seller-plot-detail-page"
import { SellerPlotsPage } from "@/routes/seller-plots-page"
import { ToastProvider } from "@/shared/ui/toast"

/** #765: UC10/UC11 actions and the plot labels on "Lô đất của tôi". */

const stub = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn(), keys: 0 }))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => `key-${++stub.keys}`,
  apiClient: { get: stub.get, post: stub.post, delete: stub.delete },
}))
vi.mock("@/routes/layouts/app-page-shell", () => ({
  AppPageShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))
vi.mock("@/features/eudr", async (original) => ({
  ...(await original<typeof import("@/features/eudr")>()),
  PlotEudrLayersPanel: () => null,
  usePlotEudrAssessment: () => ({ data: undefined }),
}))

const PLOT = "5b1e2c3d-4f5a-4b6c-8d7e-9f0a1b2c3d4e"

function plot(overrides: Record<string, unknown> = {}) {
  return {
    registryEntryId: PLOT,
    householdLabel: "Hộ Lê Văn A",
    geometryType: "POLYGON",
    areaHectares: 2.5,
    source: "KML_IMPORT",
    declaredProvince: "DAK_LAK",
    provinceMismatch: false,
    geoVerificationStatus: "CHECKED",
    geoRiskLevel: "HIGH_RISK",
    importedAt: "2026-11-29T03:00:00Z",
    verificationLevel: "SELF_DECLARED",
    cadastralExtractStatus: null,
    fieldPhotoVerifiedAt: null,
    review: null,
    ...overrides,
  }
}

function serve(item: unknown) {
  stub.get.mockResolvedValue({
    data: { content: [item], page: 0, size: 20, totalElements: 1, totalPages: 1 },
  })
}

function apiError(status: number, code: string) {
  return new AxiosError("failed", undefined, undefined, undefined, {
    status,
    statusText: "",
    headers: {},
    config: { headers: {} },
    data: { timestamp: "2026-12-20T00:00:00Z", status, error: "", code, message: code, path: "", traceId: "t" },
  } as never)
}

function show(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route path="/seller/plots" element={<SellerPlotsPage />} />
            <Route path="/seller/plots/:id" element={<SellerPlotDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

function file(name: string, type: string, size = 1024) {
  const value = new File(["x"], name, { type })
  Object.defineProperty(value, "size", { value: size })
  return value
}

beforeEach(() => {
  vi.clearAllMocks()
  stub.keys = 0
})

afterEach(cleanup)

describe("Lô đất của tôi — labels", () => {
  it("shows verification level, extract status, field photo and review status next to the forest risk", async () => {
    serve(plot({
      verificationLevel: "CADASTRAL_BACKED",
      cadastralExtractStatus: "ACCEPTED",
      fieldPhotoVerifiedAt: "2026-12-01T02:00:00Z",
      review: { reviewId: "r1", status: "NEEDS_EVIDENCE", reasons: ["FOREST_RISK"], note: null, decidedAt: null },
    }))

    show("/seller/plots")

    const row = await screen.findByRole("link", { name: /Hộ Lê Văn A/ })
    expect(within(row).getByText("Chưa đạt sàng lọc EUDR")).toBeTruthy()
    expect(within(row).getByText("Có trích lục địa chính")).toBeTruthy()
    expect(within(row).getByText("Trích lục đã qua kiểm tra")).toBeTruthy()
    expect(within(row).getByText("Đã xác minh bằng ảnh tại vườn")).toBeTruthy()
    expect(within(row).getByText("Xem xét: Chờ bên bán bổ sung")).toBeTruthy()
  })

  it("still renders a page whose review carries a reason this build does not know", async () => {
    serve(plot({
      review: { reviewId: "r1", status: "OPEN", reasons: ["LAND_DOCUMENT"], note: null, decidedAt: null },
    }))

    show("/seller/plots")

    const row = await screen.findByRole("link", { name: /Hộ Lê Văn A/ })
    expect(within(row).getByText("Xem xét: Chờ xem xét")).toBeTruthy()
  })

  it("reads a plot without the UC10-UC12 fields as self declared with no extra labels", async () => {
    const legacy: Record<string, unknown> = plot()
    delete legacy.verificationLevel
    delete legacy.cadastralExtractStatus
    delete legacy.fieldPhotoVerifiedAt
    delete legacy.review
    serve(legacy)

    show("/seller/plots")

    const row = await screen.findByRole("link", { name: /Hộ Lê Văn A/ })
    expect(within(row).getByText("Tự khai báo")).toBeTruthy()
    expect(within(row).queryByText(/Trích lục/)).toBeNull()
  })
})

describe("UC10 cadastral extract", () => {
  it("shows MSG23 while the extract is scanned and MSG24 when the scan rejected it", async () => {
    serve(plot({ cadastralExtractStatus: "PENDING_SCAN" }))
    show(`/seller/plots/${PLOT}`)
    expect(await screen.findByText("Tệp đang được kiểm tra. Bạn có thể dùng tệp khi kiểm tra xong.")).toBeTruthy()
    cleanup()

    serve(plot({ cadastralExtractStatus: "REJECTED" }))
    show(`/seller/plots/${PLOT}`)
    expect(await screen.findByText(/Tệp không qua kiểm tra bảo mật và không dùng được/)).toBeTruthy()
  })

  it("uploads the raw file with a new Idempotency-Key per attempt", async () => {
    serve(plot())
    stub.post.mockResolvedValue({ data: { registryEntryId: PLOT, fileId: "f1", status: "PENDING_SCAN" } })
    show(`/seller/plots/${PLOT}`)
    const input = await screen.findByLabelText("Tải lên trích lục địa chính")

    fireEvent.change(input, { target: { files: [file("extract.pdf", "application/pdf")] } })
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    fireEvent.change(input, { target: { files: [file("extract.png", "image/png")] } })
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(2))

    const [url, body, config] = stub.post.mock.calls[0]
    expect(url).toBe(`/api/v1/plots/${PLOT}/cadastral-extract`)
    expect(body).toBeInstanceOf(File)
    expect(config.headers["Content-Type"]).toBe("application/pdf")
    expect(config.headers["Idempotency-Key"]).toBe("key-1")
    expect(stub.post.mock.calls[1][2].headers["Idempotency-Key"]).toBe("key-2")
  })

  it("refuses a file over 10 MiB or of another type without sending it", async () => {
    serve(plot())
    show(`/seller/plots/${PLOT}`)
    const input = await screen.findByLabelText("Tải lên trích lục địa chính")

    fireEvent.change(input, { target: { files: [file("big.pdf", "application/pdf", 10 * 1024 * 1024 + 1)] } })
    expect(await screen.findByText("Tệp vượt quá 10 MB. Vui lòng chọn tệp nhỏ hơn.")).toBeTruthy()
    fireEvent.change(input, { target: { files: [file("extract.docx", "application/msword")] } })
    expect(await screen.findByText("Chỉ nhận tệp JPG, PNG hoặc PDF.")).toBeTruthy()
    expect(stub.post).not.toHaveBeenCalled()
  })

  it("decides by extension when the browser gives no MIME type and sends the mapped type", async () => {
    serve(plot())
    stub.post.mockResolvedValue({ data: { registryEntryId: PLOT, fileId: "f1", status: "PENDING_SCAN" } })
    show(`/seller/plots/${PLOT}`)
    const input = await screen.findByLabelText("Tải lên trích lục địa chính")

    fireEvent.change(input, { target: { files: [file("extract.PDF", "")] } })
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post.mock.calls[0][2].headers["Content-Type"]).toBe("application/pdf")

    fireEvent.change(input, { target: { files: [file("notes.txt", "")] } })
    expect(await screen.findByText("Chỉ nhận tệp JPG, PNG hoặc PDF.")).toBeTruthy()
    expect(stub.post).toHaveBeenCalledTimes(1)
  })

  it.each([
    ["scan.jpg", "", "image/jpeg"],
    ["scan.jpeg", "", "image/jpeg"],
    ["scan.png", "", "image/png"],
    ["scan.pdf", "", "application/pdf"],
    ["scan.jpg", "image/jpg", "image/jpeg"],
    ["scan.pdf", "application/pdf", "application/pdf"],
    ["scan", "", ""],
    ["scan.heic", "", ""],
  ])("reads %s with browser type %j as %j", (name, type, expected) => {
    expect(plotFileContentType(file(name, type))).toBe(expected)
  })
})

describe("UC11 field photo", () => {
  it("offers the camera action on a HIGH_RISK or INCONCLUSIVE plot only", async () => {
    serve(plot({ geoRiskLevel: "INCONCLUSIVE" }))
    show(`/seller/plots/${PLOT}`)
    const input = await screen.findByLabelText("Chụp ảnh tại vườn")
    expect(input.getAttribute("accept")).toBe("image/jpeg")
    expect(input.getAttribute("capture")).toBe("environment")
    cleanup()

    serve(plot({ geoRiskLevel: "LOW_RISK" }))
    show(`/seller/plots/${PLOT}`)
    expect(await screen.findByText(/Chỉ lô có rủi ro rừng cao hoặc chưa kết luận/)).toBeTruthy()
    expect(screen.queryByLabelText("Chụp ảnh tại vườn")).toBeNull()
  })

  it.each([
    ["PHOTO_GPS_MISSING", /không có dữ liệu vị trí GPS/],
    ["PHOTO_TOO_OLD", /quá 7 ngày/],
    ["PHOTO_OUTSIDE_PLOT", /không được chụp bên trong lô đất đã đăng ký/],
  ])("shows the message of 422 %s", async (code, message) => {
    serve(plot())
    stub.post.mockRejectedValue(apiError(422, code))
    show(`/seller/plots/${PLOT}`)

    fireEvent.change(await screen.findByLabelText("Chụp ảnh tại vườn"), {
      target: { files: [file("photo.jpg", "image/jpeg")] },
    })

    expect(await screen.findByText(message)).toBeTruthy()
    expect(stub.post.mock.calls[0][0]).toBe(`/api/v1/plots/${PLOT}/field-photos`)
  })

  it.each([
    ["photo.jpg", ""],
    ["photo.JPEG", ""],
    ["photo.jpg", "image/jpg"],
  ])("accepts %s with browser type %j and sends image/jpeg", async (name, type) => {
    serve(plot())
    stub.post.mockResolvedValue({ data: { registryEntryId: PLOT, fileId: "f1", status: "PENDING_SCAN" } })
    show(`/seller/plots/${PLOT}`)

    fireEvent.change(await screen.findByLabelText("Chụp ảnh tại vườn"), {
      target: { files: [file(name, type)] },
    })

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post.mock.calls[0][2].headers["Content-Type"]).toBe("image/jpeg")
  })

  it("refuses a PNG field photo without a MIME type", async () => {
    serve(plot())
    show(`/seller/plots/${PLOT}`)

    fireEvent.change(await screen.findByLabelText("Chụp ảnh tại vườn"), {
      target: { files: [file("photo.png", "")] },
    })

    expect(await screen.findByText("Chỉ nhận ảnh JPEG chụp bằng máy ảnh.")).toBeTruthy()
    expect(stub.post).not.toHaveBeenCalled()
  })

  it("shows when a field photo verified the plot", async () => {
    serve(plot({ fieldPhotoVerifiedAt: "2026-12-01T02:00:00Z" }))
    show(`/seller/plots/${PLOT}`)
    expect(await screen.findByText(/Đã xác minh bằng ảnh tại vườn/)).toBeTruthy()
  })
})

describe("Sửa lô / Xoá lô", () => {
  it("locks editing while an OPERATOR review is open", async () => {
    serve(plot({ review: { reviewId: "r1", status: "OPEN", reasons: ["OVERLAP"], note: null, decidedAt: null } }))
    show(`/seller/plots/${PLOT}`)

    const edit = await screen.findByRole("button", { name: "Sửa lô" })
    expect((edit as HTMLButtonElement).disabled).toBe(true)
  })

  it("asks for evidence and locks editing while a review needs evidence", async () => {
    serve(plot({
      geoRiskLevel: "INCONCLUSIVE",
      review: { reviewId: "r1", status: "NEEDS_EVIDENCE", reasons: ["FOREST_RISK"], note: null, decidedAt: null },
    }))
    show(`/seller/plots/${PLOT}`)

    const edit = await screen.findByRole("button", { name: "Sửa lô" })
    expect((edit as HTMLButtonElement).disabled).toBe(true)
    expect(
      screen.getByText("Cần bổ sung bằng chứng: tải trích lục địa chính hoặc chụp ảnh tại vườn.")
    ).toBeTruthy()
    expect(screen.getByText("Cần bổ sung bằng chứng")).toBeTruthy()
    expect(screen.queryByText(/xác minh biến động/)).toBeNull()
  })

  it("keeps the verifying copy while a review is OPEN", async () => {
    serve(plot({ review: { reviewId: "r1", status: "OPEN", reasons: ["OVERLAP"], note: null, decidedAt: null } }))
    show(`/seller/plots/${PLOT}`)

    expect(await screen.findByText("Lô đất đang được xác minh biến động")).toBeTruthy()
    expect(screen.queryByText(/Cần bổ sung bằng chứng/)).toBeNull()
  })

  it("explains 409 PLOT_UNDER_REVIEW", () => {
    expect(catalogErrorMessage(apiError(409, "PLOT_UNDER_REVIEW"))).toMatch(/đang được vận hành xem xét/)
  })

  it("explains 409 EMAIL_NOT_VERIFIED in Vietnamese (#474)", () => {
    expect(catalogErrorMessage(apiError(409, "EMAIL_NOT_VERIFIED"))).toMatch(/xác minh email/)
  })
})
