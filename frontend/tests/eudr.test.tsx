// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"
import { setupServer } from "msw/node"

import {
  ContractEudrPackageTab,
  OperatorEvidencePackagesPanel,
  PlotEudrLayersPanel,
  validateEudrLayer3Conclusion,
} from "@/features/eudr"
import { eudrHandlers, resetEudrMockStore } from "@/mocks/handlers/eudr"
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

const server = setupServer(...eudrHandlers)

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
  resetEudrMockStore()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderWithProviders(
  ui: React.ReactNode,
  roles: ("BUYER" | "SELLER" | "OPERATOR")[]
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

describe("EUDR D134 Layer 3 validation rules", () => {
  it("refuses NOT_DEFORESTATION when only legal documents are provided (no imagery)", () => {
    const res = validateEudrLayer3Conclusion(
      "NOT_DEFORESTATION",
      [{ type: "LAND_USE_CERTIFICATE", reference: "so-do-001" }],
      "Đã kiểm tra sổ đỏ khớp lô đất cà phê"
    )
    expect(res.valid).toBe(false)
    expect(res.reason).toContain("ảnh vệ tinh lịch sử hoặc ảnh thực địa")
  })

  it("accepts NOT_DEFORESTATION when historical satellite imagery or field photo is attached", () => {
    const res = validateEudrLayer3Conclusion(
      "NOT_DEFORESTATION",
      [{ type: "HISTORICAL_SATELLITE_IMAGERY", reference: "Sentinel-2 2020-11" }],
      "Ảnh lịch sử xác nhận vườn cà phê tái canh"
    )
    expect(res.valid).toBe(true)
  })
})

describe("EUDR 3-layer plot panel & evidence packages (MSW planned handlers)", () => {
  it("renders 3 separate EUDR labels and expands 4 Layer 2 satellite questions", async () => {
    renderWithProviders(
      <PlotEudrLayersPanel registryEntryId="70000000-0000-4000-8000-000000000001" />,
      ["SELLER"]
    )
    expect(await screen.findByText("Sàng lọc EUDR 3 tầng")).toBeTruthy()
    expect(screen.getByText("Sổ đỏ / GCN quyền sử dụng đất")).toBeTruthy()
    expect(screen.getByText("Tầng 2 — Đối chiếu vệ tinh cây lâu năm")).toBeTruthy()

    await userEvent.click(
      screen.getByRole("button", { name: "Xem chi tiết 4 tiêu chí vệ tinh" })
    )
    expect(
      screen.getByText("Có biến động tán cây sau mốc 31/12/2020?")
    ).toBeTruthy()
  })

  it("allows buyer to request original documents and seller to approve generating supplement ZIP", async () => {
    const contractId = "20000000-0000-4000-8000-000000000099"
    const buyerView = renderWithProviders(
      <ContractEudrPackageTab contractId={contractId} active={true} />,
      ["BUYER"]
    )
    expect(await screen.findByText("Gói bằng chứng EUDR chính thức")).toBeTruthy()
    expect(screen.getByRole("button", { name: /Tải PDF/ })).toBeTruthy()

    await userEvent.click(
      screen.getByRole("button", { name: "Yêu cầu giấy tờ gốc" })
    )
    const reasonInput = screen.getByLabelText(/Lý do yêu cầu giấy tờ gốc/)
    await userEvent.type(
      reasonInput,
      "Cơ quan EU yêu cầu đối chiếu bản gốc sổ đỏ của lô đất"
    )
    await userEvent.click(screen.getByRole("button", { name: "Gửi yêu cầu" }))
    expect(
      await screen.findByText("Chờ bên bán quyết định")
    ).toBeTruthy()

    buyerView.unmount()

    renderWithProviders(
      <ContractEudrPackageTab contractId={contractId} active={true} />,
      ["SELLER"]
    )
    const approveBtn = await screen.findByRole("button", {
      name: "Chấp thuận chia sẻ",
    })
    await userEvent.click(approveBtn)
    expect(
      await screen.findByText("Gói bổ sung giấy tờ gốc (ZIP)")
    ).toBeTruthy()
    expect(
      screen.getByRole("button", { name: /Tải ZIP giấy tờ gốc/ })
    ).toBeTruthy()
  })

  it("allows operator to regenerate a GENERATION_FAILED evidence package", async () => {
    renderWithProviders(<OperatorEvidencePackagesPanel />, ["OPERATOR"])
    expect(
      await screen.findByText("Lỗi tạo tệp — cần chạy lại")
    ).toBeTruthy()

    await userEvent.click(screen.getByRole("button", { name: /Tạo lại tệp/ }))
    expect(
      await screen.findByText(/Đã xếp hàng tạo lại tệp gói bằng chứng/)
    ).toBeTruthy()
  })
})
