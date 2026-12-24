// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { MemoryRouter, Route, Routes } from "react-router-dom"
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

import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  FALLBACK_FAILED_LEG_REASON,
  failedLegReasonLabel,
  getFailedMoneyLegActions,
} from "@/features/escrow"
import {
  CONTRACT_2_ID,
  CONTRACT_ID,
  OPERATOR_ID,
  PENDING_CONTRACT_ID,
} from "@/mocks/fixtures/bf04"
import { escrowHandlers } from "@/mocks/handlers/escrow"
import { OperationsPage } from "@/routes/operations-page"
import { RemedyRetryPage } from "@/routes/remedy-retry-page"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(
  http.get("*/api/v1/users/me", () =>
    HttpResponse.json({
      userId: OPERATOR_ID,
      role: "OPERATOR",
      email: "operator@agricontract.vn",
      emailVerified: true,
      organizationName: "Vận hành AgriContract",
      verificationStatus: "VERIFIED",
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
  http.get("*/api/v1/admin/plot-reviews", () =>
    HttpResponse.json({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
  ),
  http.get("*/api/v1/contracts/milestone-funding-failures", () =>
    HttpResponse.json({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
  ),
  ...escrowHandlers
)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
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

function renderRoutes(initialPath: string, roles: AppRole[] = ["OPERATOR"]) {
  useAuthStore.setState({
    authenticated: true,
    userId: OPERATOR_ID,
    roles,
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[initialPath]}>
          <Routes>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route path="/operations" element={<OperationsPage />} />
              <Route path="/operations/remedy" element={<RemedyRetryPage />} />
            </Route>
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

describe("Failed money legs reason labels and actions (spec §6)", () => {
  it("maps known bank/escrow failure codes and falls back for unknown raw text", () => {
    expect(failedLegReasonLabel("INSUFFICIENT_BALANCE")).toBe(
      "Tài khoản không đủ số dư"
    )
    expect(failedLegReasonLabel("SYSTEM_LOCKED")).toBe(
      "Hệ thống ngân hàng đang bị khoá khẩn cấp"
    )
    expect(failedLegReasonLabel("SYSTEM_LOCK_ACTIVE")).toBe(
      "Hệ thống ngân hàng đang bị khoá khẩn cấp"
    )
    expect(failedLegReasonLabel("KILL_SWITCH_ACTIVE")).toBe(
      "Hệ thống ngân hàng đang bị khoá khẩn cấp"
    )
    expect(failedLegReasonLabel("UNKNOWN_RAW_BANK_ERROR")).toBe(
      FALLBACK_FAILED_LEG_REASON
    )
    expect(failedLegReasonLabel(null)).toBe(FALLBACK_FAILED_LEG_REASON)
  })

  it("computes actions per kind and auto-retry note only when SETTLEMENT_LEG has nextAttemptAt", () => {
    expect(
      getFailedMoneyLegActions(
        { kind: "DEPOSIT_LOCK", nextAttemptAt: null },
        ["OPERATOR"]
      )
    ).toEqual({
      canRetryDepositLock: true,
      canRetryRemedyLegs: false,
      canRetry: true,
      showAutoRetryNote: false,
    })

    expect(
      getFailedMoneyLegActions(
        { kind: "REMEDY_LEG", nextAttemptAt: null },
        ["OPERATOR"]
      )
    ).toEqual({
      canRetryDepositLock: false,
      canRetryRemedyLegs: true,
      canRetry: true,
      showAutoRetryNote: false,
    })

    expect(
      getFailedMoneyLegActions(
        { kind: "SETTLEMENT_LEG", nextAttemptAt: "2026-12-24T06:00:00Z" },
        ["OPERATOR"]
      )
    ).toEqual({
      canRetryDepositLock: false,
      canRetryRemedyLegs: false,
      canRetry: false,
      showAutoRetryNote: true,
    })

    expect(
      getFailedMoneyLegActions(
        { kind: "SETTLEMENT_LEG", nextAttemptAt: null },
        ["OPERATOR"]
      )
    ).toEqual({
      canRetryDepositLock: false,
      canRetryRemedyLegs: false,
      canRetry: false,
      showAutoRetryNote: false,
    })
  })
})

describe("Failed money legs queue (/operations/remedy)", () => {
  it("renders all three kinds, hides null org names, shows no button for SETTLEMENT_LEG, and highlights ?contractId=", async () => {
    renderRoutes(`/operations/remedy?contractId=${CONTRACT_ID}`)

    expect(await screen.findByText(`HĐ ${PENDING_CONTRACT_ID.slice(0, 8)}`)).toBeTruthy()
    expect(screen.getByText(`HĐ ${CONTRACT_ID.slice(0, 8)}`)).toBeTruthy()
    expect(screen.getByText(`HĐ ${CONTRACT_2_ID.slice(0, 8)}`)).toBeTruthy()

    // Only DEPOSIT_LOCK and REMEDY_LEG have "Gửi lại" buttons (2 buttons, not 3).
    expect(screen.getAllByRole("button", { name: "Gửi lại" })).toHaveLength(2)
    expect(screen.getByText("Hệ thống tự gửi lại lệnh này.")).toBeTruthy()
    expect(screen.getByText("Từ email")).toBeTruthy()
    expect(screen.queryByText("null")).toBeNull()
    expect(screen.queryByText("RAW_UPSTREAM_TIMEOUT")).toBeNull()
    expect(
      screen.getByText("Ngân hàng từ chối hoặc không phản hồi")
    ).toBeTruthy()
  })

  it("retries DEPOSIT_LOCK and REMEDY_LEG on whole contract, reuses Idempotency-Key on failure retry, and refetches on 204 without removing row locally", async () => {
    const user = userEvent.setup()
    const depositKeys: string[] = []
    let failDepositOnce = true
    let listCalls = 0
    let remedyCalled = false

    server.use(
      http.get("*/api/v1/escrows/failed-legs", () => {
        listCalls += 1
        return HttpResponse.json({
          content: [
            {
              kind: "DEPOSIT_LOCK",
              contractId: PENDING_CONTRACT_ID,
              milestoneId: null,
              amount: "77500000.00",
              failureReason: "INSUFFICIENT_BALANCE",
              failedAttempts: 3,
              nextAttemptAt: null,
              buyerOrgName: null,
              sellerOrgName: null,
            },
            {
              kind: "REMEDY_LEG",
              contractId: CONTRACT_ID,
              milestoneId: "a1100000-0000-4000-8000-000000000001",
              amount: "15000000.00",
              failureReason: "SYSTEM_LOCKED",
              failedAttempts: 5,
              nextAttemptAt: null,
              buyerOrgName: null,
              sellerOrgName: null,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 2,
          totalPages: 1,
        })
      }),
      http.post(
        `*/api/v1/contracts/${PENDING_CONTRACT_ID}/activation/retry-deposit-lock`,
        ({ request }) => {
          depositKeys.push(request.headers.get("Idempotency-Key") ?? "")
          if (failDepositOnce) {
            failDepositOnce = false
            return HttpResponse.json(
              {
                timestamp: "2026-12-24T05:00:00Z",
                status: 503,
                error: "Service Unavailable",
                code: "BANK_LEDGER_UNAVAILABLE",
                message: "Try again",
                path: `/api/v1/contracts/${PENDING_CONTRACT_ID}/activation/retry-deposit-lock`,
                traceId: "t-retry-503",
              },
              { status: 503 }
            )
          }
          return new HttpResponse(null, { status: 204 })
        }
      ),
      http.post(
        `*/api/v1/contracts/${CONTRACT_ID}/remedy/retry-legs`,
        () => {
          remedyCalled = true
          return new HttpResponse(null, { status: 204 })
        }
      )
    )

    renderRoutes("/operations/remedy")

    const retryButtons = await screen.findAllByRole("button", { name: "Gửi lại" })
    const callsBeforeRetry = listCalls

    // 1. Trigger DEPOSIT_LOCK retry -> fail once -> retry with identical Idempotency-Key
    await user.click(retryButtons[0]!)
    const dialog = await screen.findByRole("dialog")
    expect(
      within(dialog).getByText(/mọi lệnh khoá cọc đang bị lỗi của hợp đồng này/i)
    ).toBeTruthy()

    const confirmBtn = within(dialog).getByRole("button", {
      name: "Gửi lại cho hợp đồng",
    })
    await user.click(confirmBtn)
    expect(
      await within(dialog).findByText(
        "Chưa đọc được sổ cái ngân hàng. Vui lòng thử lại sau."
      )
    ).toBeTruthy()

    await user.click(confirmBtn)
    expect(
      (
        await screen.findAllByText(
          /Đã gửi yêu cầu\. Kết quả cập nhật sau ít phút\./i
        )
      ).length
    ).toBeGreaterThan(0)

    expect(depositKeys).toHaveLength(2)
    expect(depositKeys[0]).toBeTruthy()
    expect(depositKeys[1]).toBe(depositKeys[0])
    expect(listCalls).toBeGreaterThan(callsBeforeRetry)
    // Row is still rendered because server still returned it (never removed locally).
    expect(screen.getByText(`HĐ ${PENDING_CONTRACT_ID.slice(0, 8)}`)).toBeTruthy()

    // 2. Trigger REMEDY_LEG retry
    await user.click(screen.getAllByRole("button", { name: "Gửi lại" })[1]!)
    const remedyDialog = await screen.findByRole("dialog", {
      name: "Xác nhận gửi lại lệnh chế tài",
    })
    await user.click(
      within(remedyDialog).getByRole("button", { name: "Gửi lại cho hợp đồng" })
    )
    expect(remedyCalled).toBe(true)
  })
})

describe("Operations overview page (/operations)", () => {
  it("shows failed money legs totalElements and uses 'Lệnh tiền lỗi' header button", async () => {
    renderRoutes("/operations")
    expect(await screen.findByRole("button", { name: "Lệnh tiền lỗi" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Tìm hợp đồng" })).toBeNull()
    // Mock returns 3 failed legs
    expect(await screen.findByText("3")).toBeTruthy()
  })
})
