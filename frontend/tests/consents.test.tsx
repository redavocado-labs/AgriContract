// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import {
  ConsentSettingsPanel,
  getConsentAvailableActions,
} from "@/features/consents"
import { TerminationPanel } from "@/features/contracts/components/termination-panel"
import type { Contract } from "@/features/contracts/types/contract"
import { consentHandlers, resetConsentMocks } from "@/mocks/handlers/consents"
import { TermsPage } from "@/routes/terms-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "planned")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(...consentHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "planned")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  vi.stubEnv("VITE_MOCK_API", "planned")
  resetConsentMocks()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderWithProviders(
  ui: React.ReactNode,
  options?: {
    authenticated?: boolean
    userId?: string
    roles?: ("BUYER" | "SELLER" | "OPERATOR")[]
  }
) {
  useAuthStore.setState({
    authenticated: options?.authenticated ?? true,
    userId: options?.userId ?? "11111111-1111-4111-8111-111111111111",
    roles: options?.roles ?? ["BUYER"],
    authTime: Math.floor(Date.now() / 1000),
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <MemoryRouter>
      <ToastProvider>
        <QueryClientProvider client={client}>{ui}</QueryClientProvider>
      </ToastProvider>
    </MemoryRouter>
  )
}

function sampleActiveContract(overrides?: Partial<Contract>): Contract {
  return {
    id: "99999999-9999-4999-8999-999999999999",
    status: "ACTIVE",
    generation: "coffee",
    buyerId: "11111111-1111-4111-8111-111111111111",
    sellerId: "22222222-2222-4222-8222-222222222222",
    hash: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    terms: {},
    milestones: [],
    mutualTerminationProposal: null,
    mutualTerminationProposalsUsed: { BUYER: 0, SELLER: 0 },
    terminationRights: [],
    terminalDecision: null,
    ...overrides,
  } as Contract
}

describe("Consent Ledger (D136)", () => {
  it("locks TERMS_OF_USE when granted and allows toggling optional consents for parties", () => {
    expect(
      getConsentAvailableActions(
        { code: "TERMS_OF_USE", granted: true },
        ["BUYER"]
      ).canToggle
    ).toBe(false)

    expect(
      getConsentAvailableActions(
        { code: "RFQ_AUTO_INTRODUCTION", granted: true },
        ["BUYER"]
      ).canToggle
    ).toBe(true)

    expect(
      getConsentAvailableActions(
        { code: "RFQ_AUTO_INTRODUCTION", granted: true },
        ["OPERATOR"]
      ).canToggle
    ).toBe(false)
  })

  it("renders public /terms page with active TERMS_OF_USE wording and hash", async () => {
    renderWithProviders(<TermsPage />, {
      authenticated: false,
      userId: "",
      roles: [],
    })

    expect(
      await screen.findByText(/Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng/i)
    ).toBeTruthy()
    expect(screen.getByText("Phiên bản 2026.12")).toBeTruthy()
  })

  it("toggles an optional consent and records it in consent history", async () => {
    const user = userEvent.setup()
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["SELLER"] })

    expect(await screen.findByText("Điều khoản sử dụng nền tảng")).toBeTruthy()
    expect(screen.getByText("Bắt buộc")).toBeTruthy()

    const enableButton = screen.getByRole("button", { name: "Bật đồng ý" })
    await user.click(enableButton)

    expect(await screen.findByText("Đã bật đồng ý")).toBeTruthy()

    await user.click(
      screen.getByRole("button", { name: "Xem lịch sử thay đổi đồng ý" })
    )
    const historyItems = await screen.findAllByText(
      "Tự động giới thiệu tin bán tới bên mua phù hợp"
    )
    expect(historyItems.length).toBeGreaterThanOrEqual(2)
  })

  it("gates consent queries and shows unavailable banner when planned mock is off", () => {
    vi.stubEnv("VITE_MOCK_API", "")
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["BUYER"] })

    expect(
      screen.getByText(/Sổ quản lý đồng ý điện tử chưa được máy chủ hỗ trợ/i)
    ).toBeTruthy()
  })
})

describe("OTP Termination (D137)", () => {
  it("proposes mutual termination with server consent statement (no OTP)", async () => {
    const user = userEvent.setup()
    let capturedBody: Record<string, unknown> | null = null
    let capturedKey: string | null = null

    server.use(
      http.post(
        "*/api/v1/contracts/:id/termination/mutual/propose",
        async ({ request }) => {
          capturedKey = request.headers.get("Idempotency-Key")
          capturedBody = (await request.json()) as Record<string, unknown>
          return new HttpResponse(null, { status: 204 })
        }
      )
    )

    renderWithProviders(<TerminationPanel contract={sampleActiveContract()} />, {
      roles: ["BUYER"],
    })

    await user.click(
      screen.getByRole("button", { name: "Đề nghị chấm dứt theo thoả thuận" })
    )

    const dialog = await screen.findByRole("dialog")
    const submitBtn = within(dialog).getByRole("button", {
      name: "Gửi đề nghị",
    })
    expect((submitBtn as HTMLButtonElement).disabled).toBe(true)

    const checkbox = await within(dialog).findByRole("checkbox")
    await user.click(checkbox)
    expect((submitBtn as HTMLButtonElement).disabled).toBe(false)

    await user.click(submitBtn)

    expect(capturedKey).toBeTruthy()
    expect(capturedBody).toEqual({
      consentStatementVersion: "1.0",
      presentedContentHash:
        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    })
  })

  it("confirms mutual termination via initiate + 6-digit OTP verify", async () => {
    const user = userEvent.setup()
    let verifyBody: Record<string, unknown> | null = null

    server.use(
      http.post(
        "*/api/v1/contracts/:id/termination/mutual/confirm",
        async ({ request }) => {
          verifyBody = (await request.json()) as Record<string, unknown>
          return new HttpResponse(null, { status: 204 })
        }
      )
    )

    const contract = sampleActiveContract({
      mutualTerminationProposal: {
        proposedBy: "SELLER",
        proposedAt: new Date(Date.now() - 60_000).toISOString(),
        expiresAt: new Date(Date.now() + 86_400_000).toISOString(),
      },
    })

    renderWithProviders(<TerminationPanel contract={contract} />, {
      roles: ["BUYER"],
    })

    await user.click(
      screen.getByRole("button", { name: "Xác nhận chấm dứt theo thoả thuận" })
    )

    const dialog = await screen.findByRole("dialog")
    const checkbox = await within(dialog).findByRole("checkbox")
    await user.click(checkbox)

    await user.click(
      within(dialog).getByRole("button", { name: "Gửi mã OTP xác nhận" })
    )

    const otpInputs = await within(dialog).findAllByRole("textbox")
    expect(otpInputs.length).toBe(6)
    await user.type(otpInputs[0]!, "123456")

    const confirmBtn = within(dialog).getByRole("button", {
      name: "Xác nhận chấm dứt",
    })
    await user.click(confirmBtn)

    expect(verifyBody).toMatchObject({ otpCode: "123456" })
    expect(typeof verifyBody?.otpId).toBe("string")
  })
})
