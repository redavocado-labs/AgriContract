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
  describe,
  expect,
  it,
  vi,
} from "vitest"

import { ContractDetailSignTab } from "@/features/contracts/components/contract-detail-sign-tab"
import type { Contract } from "@/features/contracts/types/contract"
import { useAuthStore } from "@/shared/auth/auth-store"
import { SERVER_ACTION_STATEMENTS } from "@/mocks/fixtures/action-statements"
import { ToastProvider } from "@/shared/ui/toast"

const BUYER_ID = "11111111-1111-4111-8111-111111111111"
const SELLER_ID = "22222222-2222-4222-8222-222222222222"
const CONTRACT_ID = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
const HASH_1 = "1".repeat(64)
const HASH_2 = "2".repeat(64)
const OTP_ID = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

let mockPendingIntent: {
  action: string
  contractId: string
  step: string
  contentHash?: string
} | null = null

const ensureFreshLogin = vi.hoisted(() => vi.fn())
const initiateCalls = vi.hoisted(() => ({ count: 0 }))

vi.mock("@/features/auth", () => ({
  useFreshLogin: () => ({
    pendingIntent: mockPendingIntent,
    consumeIntent: vi.fn(() => {
      mockPendingIntent = null
    }),
    ensureFreshLogin,
    handleStepUpError: vi.fn().mockResolvedValue(false),
  }),
}))

vi.mock("@/features/organization", () => ({
  useOrganizationPermissions: () => ({
    canCreateOrSign: true,
    profile: {
      data: {
        role: "BUYER",
        email: "buyer@example.test",
        emailVerified: true,
      },
    },
  }),
}))

const server = setupServer(
  http.get("*/api/v1/contracts/consent-statements", () =>
    HttpResponse.json(SERVER_ACTION_STATEMENTS)
  ),
  http.post("*/api/v1/contracts/:id/sign/initiate", () => {
    initiateCalls.count += 1
    return HttpResponse.json({
      otpId: OTP_ID,
      expiresAt: new Date(Date.now() + 5 * 60_000).toISOString(),
    })
  }),
  http.post(
    "*/api/v1/contracts/:id/sign/verify",
    () => new HttpResponse(null, { status: 204 })
  )
)

beforeAll(() => {
  Object.defineProperty(navigator, "locks", {
    value: {
      request: (
        _name: string,
        _opts: unknown,
        cb: (lock: object) => unknown
      ) => Promise.resolve(cb({})),
    },
    configurable: true,
  })
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  mockPendingIntent = null
  ensureFreshLogin.mockReset()
  initiateCalls.count = 0
})

function sampleOfferedContract(hash = HASH_1): Contract {
  return {
    id: CONTRACT_ID,
    status: "OFFERED",
    generation: "coffee",
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    hash,
    terms: {
      agreedPrice: "96000.00",
      totalContractValue: "96000000.00",
      milestoneSchedule: [{ committedQuantity: 1000 }],
    },
    milestones: [],
  } as unknown as Contract
}

function renderTab(contract: Contract, milestoneCount = 1, loginAgeSeconds = 0) {
  useAuthStore.setState({
    authenticated: true,
    userId: BUYER_ID,
    roles: ["BUYER"],
    authTime: Math.floor(Date.now() / 1000) - loginAgeSeconds,
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const makeUi = (nextContract: Contract) => (
    <MemoryRouter>
      <ToastProvider>
        <QueryClientProvider client={client}>
          <ContractDetailSignTab
            contract={nextContract}
            milestoneCount={milestoneCount}
            totalQuantity={1000}
            unitPrice="96000.00"
            totalValue={96000000}
            canNegotiate={true}
            onViewTerms={vi.fn()}
          />
        </QueryClientProvider>
      </ToastProvider>
    </MemoryRouter>
  )
  const utils = render(makeUi(contract))
  return {
    ...utils,
    rerenderContract: (nextContract: Contract) =>
      utils.rerender(makeUi(nextContract)),
  }
}

describe("ContractDetailSignTab & SigningPanel fixes", () => {
  it("shows milestoneCount from schedule even when contract.milestones is empty", () => {
    renderTab(sampleOfferedContract(), 1)
    expect(screen.getByText("1 đợt")).toBeTruthy()
  })

  it("preserves terms-changed warning banner across hash-key remount on 409 OTP_TERMS_CHANGED and clears on re-check", async () => {
    const user = userEvent.setup()
    server.use(
      http.post("*/api/v1/contracts/:id/sign/verify", () =>
        HttpResponse.json(
          {
            status: 409,
            code: "OTP_TERMS_CHANGED",
            message: "Contract terms changed",
          },
          { status: 409 }
        )
      )
    )

    const { rerenderContract } = renderTab(sampleOfferedContract(HASH_1))

    await user.click(await screen.findByRole("checkbox"))
    await user.click(screen.getByRole("button", { name: "Ký hợp đồng" }))

    const otpGroup = await screen.findByRole("group", { name: "Nhập mã OTP" })
    const otpInputs = within(otpGroup).getAllByRole("textbox")
    for (let i = 0; i < 6; i++) {
      await user.type(otpInputs[i]!, String(i + 1))
    }
    const confirmBtn = screen.getByRole("button", { name: "Xác nhận ký" }) as HTMLButtonElement
    expect(confirmBtn.disabled).toBe(false)
    await user.click(confirmBtn)

    expect(
      await screen.findByText(/Điều khoản vừa được thay đổi nên mã OTP trước không còn dùng được/i)
    ).toBeTruthy()

    // Simulate query refetch returning a new hash (remounts SigningPanel via key)
    rerenderContract(sampleOfferedContract(HASH_2))

    expect(
      screen.getByText(/Điều khoản vừa được thay đổi nên mã OTP trước không còn dùng được/i)
    ).toBeTruthy()

    // Re-checking the consent checkbox dismisses the warning banner
    await user.click(await screen.findByRole("checkbox"))
    expect(
      screen.queryByText(/Điều khoản vừa được thay đổi nên mã OTP trước không còn dùng được/i)
    ).toBeNull()
  })

  it("continues by itself after the step-up login and shows the waiting state once signed", async () => {
    const user = userEvent.setup()
    mockPendingIntent = {
      action: "sign",
      contractId: CONTRACT_ID,
      step: "initiate",
      contentHash: HASH_1,
    }

    renderTab(sampleOfferedContract(HASH_1))

    // no second click: the code is requested as soon as the panel can sign
    const otpGroup = await screen.findByRole("group", { name: "Nhập mã OTP" })
    expect(initiateCalls.count).toBe(1)
    expect(ensureFreshLogin).not.toHaveBeenCalled()
    expect(screen.getByText(/Đã gửi mã tới b\*\*\*@example\.test/)).toBeTruthy()

    const otpInputs = within(otpGroup).getAllByRole("textbox")
    for (let i = 0; i < 6; i++) {
      await user.type(otpInputs[i]!, String(i + 1))
    }
    await user.click(screen.getByRole("button", { name: "Xác nhận ký" }))

    expect(await screen.findByText(/Đang chờ bên bán ký/i)).toBeTruthy()
    // Cooldown timer ("01:00" or "00:59") should not render when complete
    expect(screen.queryByText(/^\d{2}:\d{2}$/)).toBeNull()
  })

  it("asks for the password again when \u201cKý hợp đồng\u201d is pressed on an older login", async () => {
    const user = userEvent.setup()
    renderTab(sampleOfferedContract(HASH_1), 1, 120)

    await user.click(await screen.findByRole("checkbox"))
    await user.click(screen.getByRole("button", { name: "Ký hợp đồng" }))

    expect(ensureFreshLogin).toHaveBeenCalledWith(
      {
        action: "sign",
        contractId: CONTRACT_ID,
        step: "initiate",
        contentHash: HASH_1,
      },
      true
    )
    expect(initiateCalls.count).toBe(0)
  })

  it("does not send a code after the login when the terms changed meanwhile", async () => {
    mockPendingIntent = {
      action: "sign",
      contractId: CONTRACT_ID,
      step: "initiate",
      contentHash: HASH_1,
    }

    renderTab(sampleOfferedContract(HASH_2))

    expect(
      await screen.findByText(/Điều khoản đã thay đổi trong lúc bạn đăng nhập lại/i)
    ).toBeTruthy()
    expect(initiateCalls.count).toBe(0)
    expect(await screen.findByRole("checkbox")).toBeTruthy()
  })

  it("keeps the user on the page when the server refuses the code for an old login", async () => {
    const user = userEvent.setup()
    server.use(
      http.post("*/api/v1/contracts/:id/sign/verify", () =>
        HttpResponse.json(
          { status: 403, code: "STEP_UP_REQUIRED", message: "Step-up required" },
          { status: 403 }
        )
      )
    )
    renderTab(sampleOfferedContract(HASH_1))

    await user.click(await screen.findByRole("checkbox"))
    await user.click(screen.getByRole("button", { name: "Ký hợp đồng" }))
    const otpGroup = await screen.findByRole("group", { name: "Nhập mã OTP" })
    const otpInputs = within(otpGroup).getAllByRole("textbox")
    for (let i = 0; i < 6; i++) {
      await user.type(otpInputs[i]!, String(i + 1))
    }
    await user.click(screen.getByRole("button", { name: "Xác nhận ký" }))

    expect(await screen.findByText(/Đã quá 5 phút kể từ lúc bạn đăng nhập lại/i)).toBeTruthy()
    expect(ensureFreshLogin).not.toHaveBeenCalled()
  })

  it("reads signedBy: the other party signed, then both signed", async () => {
    const sellerSigned = {
      ...sampleOfferedContract(HASH_1),
      signedBy: [{ role: "SELLER", signedAt: "2026-12-04T02:00:00Z" }],
    } as Contract
    const { rerenderContract } = renderTab(sellerSigned)
    expect(screen.getByText(/Bên bán đã ký lúc/)).toBeTruthy()
    expect(await screen.findByRole("checkbox")).toBeTruthy()

    rerenderContract({
      ...sellerSigned,
      signedBy: [
        { role: "SELLER", signedAt: "2026-12-04T02:00:00Z" },
        { role: "BUYER", signedAt: "2026-12-04T02:05:00Z" },
      ],
    } as Contract)
    expect(screen.getByText(/Bạn đã ký lúc/)).toBeTruthy()
    expect(screen.getByText(/đủ hai chữ ký/)).toBeTruthy()
    expect(screen.queryByRole("checkbox")).toBeNull()
  })
})
