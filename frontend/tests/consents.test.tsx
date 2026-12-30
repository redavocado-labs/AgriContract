// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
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
import { OrganizationForm } from "@/features/organization/components/organization-form"
import { RequireOrganizationProfile } from "@/features/organization/components/organization-guards"
import { TERMS_OF_USE_STATEMENT } from "@/mocks/fixtures/terms-of-use"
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

const LISTING_LABEL = /tự động giới thiệu tin mở bán của tổ chức/
const LISTING_WORDING = {
  code: "LISTING_AUTO_INTRODUCTION",
  scopeType: "LISTING",
  statementVersion: "7.1",
  statementHash: "a".repeat(64),
  text: "Câu chữ chỉ có ở máy chủ.",
  documentUrl: null,
}

/** The first read answers the first wording, every later read the last one. */
function serveListingWordings(...wordings: (typeof LISTING_WORDING)[]) {
  let reads = 0
  server.use(
    http.get("*/api/v1/consents/statements/LISTING_AUTO_INTRODUCTION", () =>
      HttpResponse.json(wordings[Math.min(reads++, wordings.length - 1)])
    )
  )
}

/** Collects the PUT bodies; with a hash in force, any other hash is a 409. */
function captureConsentPuts(hashInForce?: string) {
  const bodies: Record<string, unknown>[] = []
  server.use(
    http.put("*/api/v1/consents", async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      bodies.push(body)
      if (hashInForce && body.presentedStatementHash !== hashInForce)
        return HttpResponse.json(
          { code: "CONSENT_STATEMENT_OUTDATED" },
          { status: 409 }
        )
      return HttpResponse.json({
        code: body.code,
        scopeType: body.scopeType,
        scopeId: body.scopeId,
        granted: body.granted,
      })
    })
  )
  return bodies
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

    await user.click(screen.getByRole("button", { name: "Bật đồng ý" }))
    await user.click(await screen.findByRole("checkbox", { name: LISTING_LABEL }))
    await user.click(screen.getByRole("button", { name: "Xác nhận đồng ý" }))

    expect(await screen.findByText("Đã bật đồng ý")).toBeTruthy()
    expect(
      screen.queryByRole("button", { name: "Xác nhận đồng ý" })
    ).toBeNull()

    await user.click(
      screen.getByRole("button", { name: "Xem lịch sử thay đổi đồng ý" })
    )
    const historyItems = await screen.findAllByText(
      "Tự động giới thiệu tin bán tới bên mua phù hợp"
    )
    expect(historyItems.length).toBeGreaterThanOrEqual(2)
  })

  it("shows the server's wording before a grant and sends the version and hash of that wording", async () => {
    const user = userEvent.setup()
    const bodies = captureConsentPuts()
    serveListingWordings(LISTING_WORDING)
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["SELLER"] })

    await user.click(await screen.findByRole("button", { name: "Bật đồng ý" }))
    const dialog = await screen.findByRole("dialog")
    const checkbox = await within(dialog).findByRole("checkbox", {
      name: LISTING_WORDING.text,
    })
    expect(within(dialog).getByText("Phiên bản 7.1")).toBeTruthy()
    const confirm = within(dialog).getByRole("button", { name: "Xác nhận đồng ý" })
    expect((confirm as HTMLButtonElement).disabled).toBe(true)
    expect(bodies).toEqual([])

    await user.click(checkbox)
    await user.click(confirm)

    await waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({
      code: "LISTING_AUTO_INTRODUCTION",
      granted: true,
      statementVersion: "7.1",
      presentedStatementHash: LISTING_WORDING.statementHash,
    })
  })

  it("asks again with the new wording when the one on screen is no longer in force", async () => {
    const user = userEvent.setup()
    const next = {
      ...LISTING_WORDING,
      statementVersion: "7.2",
      statementHash: "b".repeat(64),
      text: "Câu chữ mới của máy chủ.",
    }
    const bodies = captureConsentPuts(next.statementHash)
    serveListingWordings(LISTING_WORDING, next)
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["SELLER"] })

    await user.click(await screen.findByRole("button", { name: "Bật đồng ý" }))
    await user.click(
      await screen.findByRole("checkbox", { name: LISTING_WORDING.text })
    )
    await user.click(screen.getByRole("button", { name: "Xác nhận đồng ý" }))

    const renewed = await screen.findByRole("checkbox", { name: next.text })
    const confirm = screen.getByRole("button", { name: "Xác nhận đồng ý" })
    expect((confirm as HTMLButtonElement).disabled).toBe(true)
    await user.click(renewed)
    await user.click(confirm)

    await waitFor(() => expect(bodies).toHaveLength(2))
    expect(bodies.map((body) => body.presentedStatementHash)).toEqual([
      LISTING_WORDING.statementHash,
      next.statementHash,
    ])
  })

  it("records nothing when the dialog is cancelled or the wording cannot be loaded", async () => {
    const user = userEvent.setup()
    const bodies = captureConsentPuts()
    server.use(
      http.get(
        "*/api/v1/consents/statements/:code",
        () => new HttpResponse(null, { status: 503 })
      )
    )
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["SELLER"] })

    await user.click(await screen.findByRole("button", { name: "Bật đồng ý" }))
    expect(
      await screen.findByText("Không tải được nội dung cam kết từ máy chủ.")
    ).toBeTruthy()
    expect(
      (screen.getByRole("button", { name: "Xác nhận đồng ý" }) as HTMLButtonElement)
        .disabled
    ).toBe(true)
    await user.click(screen.getByRole("button", { name: "Huỷ" }))

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull())
    expect(bodies).toEqual([])
  })

  it("withdraws with one click", async () => {
    const user = userEvent.setup()
    const bodies = captureConsentPuts()
    renderWithProviders(<ConsentSettingsPanel />, { roles: ["BUYER"] })

    await user.click(await screen.findByRole("button", { name: "Rút đồng ý" }))

    await waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({
      code: "RFQ_AUTO_INTRODUCTION",
      granted: false,
    })
    expect(
      screen.queryByRole("button", { name: "Xác nhận đồng ý" })
    ).toBeNull()
  })
})

const PROFILE = {
  userId: "11111111-1111-4111-8111-111111111111",
  role: "BUYER",
  organizationName: "Công ty Tây Nguyên",
  email: "buyer@example.test",
  emailVerified: true,
  phone: null,
  address: null,
  verificationStatus: "PENDING",
}
const TERMS_LABEL = /Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng/

function acceptedState(statementVersion: string) {
  return {
    code: "TERMS_OF_USE",
    scopeType: "PLATFORM",
    scopeId: "platform",
    granted: true,
    consentRecordId: "c1000000-0000-4000-8000-000000000001",
    statementVersion,
    organizationId: null,
    changedAt: "2026-11-20T08:00:00Z",
    changedByUserId: PROFILE.userId,
  }
}

function renderGate(roles: ("BUYER" | "OPERATOR")[] = ["BUYER"]) {
  server.use(
    http.get("*/api/v1/users/me", () => HttpResponse.json(PROFILE))
  )
  renderWithProviders(
    <Routes>
      <Route element={<RequireOrganizationProfile />}>
        <Route path="/" element={<p>Trang làm việc</p>} />
      </Route>
    </Routes>,
    { roles }
  )
}

describe("Terms of use gate (#851)", () => {
  it("lets an account through that accepted the version in force", async () => {
    renderGate()
    expect(await screen.findByText("Trang làm việc")).toBeTruthy()
  })

  it.each([
    ["never accepted", []],
    ["accepted an older version", [acceptedState("2025.01")]],
  ])("blocks an account that %s until it accepts", async (_, states) => {
    const user = userEvent.setup()
    let body: Record<string, unknown> | null = null
    server.use(
      http.get("*/api/v1/consents", () =>
        HttpResponse.json(body ? [acceptedState("2026.12")] : states)
      ),
      http.put("*/api/v1/consents", async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(acceptedState("2026.12"))
      })
    )
    renderGate()

    const accept = await screen.findByRole("button", {
      name: "Đồng ý và tiếp tục",
    })
    expect(screen.queryByText("Trang làm việc")).toBeNull()
    expect((accept as HTMLButtonElement).disabled).toBe(true)
    await user.click(screen.getByRole("checkbox", { name: TERMS_LABEL }))
    await user.click(accept)

    expect(await screen.findByText("Trang làm việc")).toBeTruthy()
    expect(body).toEqual({
      code: "TERMS_OF_USE",
      scopeType: "PLATFORM",
      scopeId: "platform",
      granted: true,
      statementVersion: TERMS_OF_USE_STATEMENT.statementVersion,
      presentedStatementHash: TERMS_OF_USE_STATEMENT.statementHash,
    })
  })

  it("stays blocked with a retry when the ledger does not answer", async () => {
    server.use(
      http.get("*/api/v1/consents", () => new HttpResponse(null, { status: 503 }))
    )
    renderGate()
    expect(
      await screen.findByText(/Không kiểm tra được trạng thái chấp thuận/)
    ).toBeTruthy()
    expect(screen.queryByText("Trang làm việc")).toBeNull()
  })

  it("never asks internal staff", async () => {
    server.use(
      http.get("*/api/v1/consents", () => new HttpResponse(null, { status: 403 }))
    )
    renderGate(["OPERATOR"])
    expect(await screen.findByText("Trang làm việc")).toBeTruthy()
  })
})

describe("Terms of use at registration (#851)", () => {
  it.each([200, 503])(
    "records the consent right after the profile, and a %i there does not fail the registration",
    async (consentStatus) => {
      const user = userEvent.setup()
      const calls: string[] = []
      server.use(
        http.post("*/api/v1/users/register", () => {
          calls.push("register")
          return HttpResponse.json(PROFILE, { status: 201 })
        }),
        http.get("*/api/v1/users/me", () => HttpResponse.json(PROFILE)),
        http.put("*/api/v1/consents", () => {
          calls.push("consent")
          return HttpResponse.json(
            consentStatus === 200 ? acceptedState("2026.12") : {},
            { status: consentStatus }
          )
        })
      )
      renderWithProviders(<OrganizationForm />)

      await user.type(screen.getByLabelText(/Tên doanh nghiệp/), "Công ty Tây Nguyên")
      await user.type(screen.getByLabelText(/Email liên hệ/), "buyer@example.test")
      await user.click(await screen.findByRole("checkbox", { name: TERMS_LABEL }))
      await user.click(screen.getByRole("button", { name: "Gửi hồ sơ doanh nghiệp" }))

      await waitFor(() => expect(calls).toEqual(["register", "consent"]))
      await waitFor(() =>
        expect(
          screen.getByRole("button", { name: "Gửi hồ sơ doanh nghiệp" })
        ).toBeTruthy()
      )
      expect(screen.queryByRole("alert")).toBeNull()
    }
  )

  it("cannot be sent while the wording is not on screen", async () => {
    server.use(
      http.get(
        "*/api/v1/consents/statements/:code",
        () => new HttpResponse(null, { status: 503 })
      )
    )
    renderWithProviders(<OrganizationForm />)
    expect(
      await screen.findByText("Không tải được nội dung cam kết từ máy chủ.")
    ).toBeTruthy()
    expect(screen.queryByRole("checkbox", { name: TERMS_LABEL })).toBeNull()
    expect(
      (screen.getByRole("button", { name: "Gửi hồ sơ doanh nghiệp" }) as HTMLButtonElement).disabled
    ).toBe(true)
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
