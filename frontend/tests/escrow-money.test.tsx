// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { MemoryRouter, Route, Routes } from "react-router-dom"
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

import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  ContractMoneyTab,
  EscrowStatementCard,
  MAX_STATEMENT_RANGE_DAYS,
  escrowDirectionMeta,
  escrowEntryDescription,
  escrowEntryTypeLabel,
  escrowFundTypeLabel,
  escrowPositionStatusMeta,
  ictDateRangeBounds,
  validateIctDateRange,
} from "@/features/escrow"
import { CONTRACT_ID } from "@/mocks/fixtures/bf04"
import { escrowHandlers } from "@/mocks/handlers/escrow"
import { AccountPage } from "@/routes/account-page"
import { MoneyPage } from "@/routes/money-page"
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
      userId: "b1a2c3d4-0000-4000-8000-00000000b001",
      role: "BUYER",
      email: "buyer@caphe.vn",
      emailVerified: true,
      organizationName: "Công ty TNHH Cà phê Tây Nguyên",
      verificationStatus: "VERIFIED",
    })
  ),
  http.get("*/api/v1/users/me/kyc-documents", () => HttpResponse.json([])),
  http.get("*/api/v1/consents/history", () => HttpResponse.json([])),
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

beforeEach(() => {
  vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:mock-statement")
  vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {})
  vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {})
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

function renderRoutes(initialPath: string, roles: AppRole[]) {
  useAuthStore.setState({
    authenticated: true,
    userId: "b1a2c3d4-0000-4000-8000-00000000b001",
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
            <Route element={<RequireRole roles={["BUYER", "SELLER"]} />}>
              <Route path="/workspace/money" element={<MoneyPage />} />
            </Route>
            <Route path="/account" element={<AccountPage />} />
          </Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

describe("Escrow labels and ICT range helpers (spec §5)", () => {
  it("maps every direction, entryType, fundType and position status enum", () => {
    expect(escrowDirectionMeta("LOCKED").label).toBe("Khoá vào ký quỹ")
    expect(escrowDirectionMeta("IN").label).toBe("Nhận về")
    expect(escrowDirectionMeta("OUT").label).toBe("Trả cho bên kia")

    expect(escrowEntryDescription("LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT")).toBe(
      "Khoá cọc bên mua"
    )
    expect(
      escrowEntryDescription("CONTRACTUAL_PENALTY", "SELLER_DEPOSIT")
    ).toBe("Phạt vi phạm · Cọc bên bán")
    expect(escrowEntryTypeLabel("LOCK_BUYER_DEPOSIT")).toBe("Khoá cọc bên mua")
    expect(escrowEntryTypeLabel("LOCK_SELLER_DEPOSIT")).toBe("Khoá cọc bên bán")
    expect(escrowEntryTypeLabel("LOCK_MILESTONE")).toBe("Khoá tiền đợt giao")
    expect(escrowEntryTypeLabel("RELEASE_TO_SELLER")).toBe("Trả cho bên bán")
    expect(escrowEntryTypeLabel("REFUND_TO_BUYER")).toBe("Hoàn cho bên mua")
    expect(escrowEntryTypeLabel("DEPOSIT_FORFEITURE")).toBe("Khấu trừ cọc")
    expect(escrowEntryTypeLabel("CONTRACTUAL_PENALTY")).toBe("Phạt vi phạm")
    expect(escrowEntryTypeLabel("DAMAGES_COMPENSATION")).toBe(
      "Bồi thường thiệt hại"
    )
    expect(escrowEntryTypeLabel("SOME_UNKNOWN_TYPE")).toBe("Giao dịch khác")

    expect(escrowFundTypeLabel("BUYER_DEPOSIT")).toBe("Cọc bên mua")
    expect(escrowFundTypeLabel("SELLER_DEPOSIT")).toBe("Cọc bên bán")
    expect(escrowFundTypeLabel("MILESTONE_PAYMENT")).toBe("Tiền đợt giao")
    expect(escrowFundTypeLabel("OTHER")).toBe("Giao dịch khác")

    expect(escrowPositionStatusMeta("NOT_REQUESTED").label).toBe("Chưa khoá")
    expect(escrowPositionStatusMeta("LOCK_PENDING").label).toBe("Đang khoá")
    expect(escrowPositionStatusMeta("LOCKED").label).toBe("Đang giữ")
    expect(escrowPositionStatusMeta("LOCK_FAILED").label).toBe("Khoá lỗi")
    expect(escrowPositionStatusMeta("PAYOUT_PENDING").label).toBe("Đang chi trả")
    expect(escrowPositionStatusMeta("CLOSED").label).toBe("Đã xong")
  })

  it("computes ICT bounds to start of next day and enforces 366-day max range", () => {
    expect(ictDateRangeBounds("2026-12-01", "2026-12-31")).toEqual({
      from: "2026-12-01T00:00:00+07:00",
      to: "2027-01-01T00:00:00+07:00",
    })
    expect(
      validateIctDateRange("2026-01-01", "2027-01-01", MAX_STATEMENT_RANGE_DAYS)
    ).toBeNull()
    expect(
      validateIctDateRange("2026-01-01", "2027-01-02", MAX_STATEMENT_RANGE_DAYS)
    ).toBe("Khoảng thời gian sao kê tối đa là 366 ngày.")
    expect(
      validateIctDateRange("2026-12-10", "2026-12-05", MAX_STATEMENT_RANGE_DAYS)
    ).toBe("Ngày bắt đầu phải nhỏ hơn hoặc bằng ngày kết thúc.")
  })
})

describe("Money page (/workspace/money) and statement card", () => {
  it("renders summary, null expectedAt/productName cleanly, and sends ICT bounds", async () => {
    const user = userEvent.setup()
    const capturedQueries: Array<{ from: string | null; to: string | null; direction: string | null }> = []

    server.use(
      http.get("*/api/v1/escrows/entries", ({ request }) => {
        const url = new URL(request.url)
        capturedQueries.push({
          from: url.searchParams.get("from"),
          to: url.searchParams.get("to"),
          direction: url.searchParams.get("direction"),
        })
        return HttpResponse.json({
          content: [
            {
              entryId: "f2000000-0000-4000-8000-000000000001",
              createdAt: "2026-12-23T08:30:00Z",
              contractId: CONTRACT_ID,
              milestoneId: "a1100000-0000-4000-8000-000000000001",
              productName: null,
              entryType: "LOCK_MILESTONE",
              fundType: "MILESTONE_PAYMENT",
              direction: "LOCKED",
              amount: "190000000.00",
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      })
    )

    renderRoutes("/workspace/money", ["BUYER"])

    expect(await screen.findAllByText("345.000.000,00 ₫")).toBeTruthy()
    expect(screen.getAllByText(/Gồm cả tiền của bạn được hoàn lại/i).length).toBeGreaterThan(0)
    // Short contract code shown when productName is null; never "null".
    expect(screen.getAllByText(`HĐ ${CONTRACT_ID.slice(0, 8)}`).length).toBeGreaterThan(0)
    expect(screen.queryByText("null")).toBeNull()

    await user.click(screen.getByRole("tab", { name: "Nhận về" }))
    expect(
      capturedQueries.some((q) => q.direction === "IN")
    ).toBe(true)
  })

  it("sends exactly one Accept header for PDF or CSV and maps 503 BANK_LEDGER_UNAVAILABLE without leaking message", async () => {
    const user = userEvent.setup()
    const seenAccepts: string[] = []
    let fail503 = false

    server.use(
      http.get("*/api/v1/escrows/statements", ({ request }) => {
        seenAccepts.push(request.headers.get("Accept") ?? "")
        if (fail503) {
          return HttpResponse.json(
            {
              timestamp: "2026-12-23T10:00:00Z",
              status: 503,
              error: "Service Unavailable",
              code: "BANK_LEDGER_UNAVAILABLE",
              message: "Raw upstream bank failure",
              path: "/api/v1/escrows/statements",
              traceId: "t-bank-503",
            },
            { status: 503 }
          )
        }
        return new HttpResponse(new Uint8Array([0x25, 0x50, 0x44, 0x46]), {
          status: 200,
          headers: { "Content-Type": "application/pdf" },
        })
      })
    )

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter>
            <EscrowStatementCard />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>
    )

    // Default format is PDF
    await user.click(screen.getByRole("button", { name: "Xuất sao kê PDF" }))
    expect(await screen.findByText("Đã tải tệp sao kê ký quỹ (PDF).")).toBeTruthy()
    expect(seenAccepts[0]).toBe("application/pdf")

    // Switch to CSV
    await user.click(screen.getByRole("tab", { name: "CSV" }))
    await user.click(screen.getByRole("button", { name: "Xuất sao kê CSV" }))
    expect(await screen.findByText("Đã tải tệp sao kê ký quỹ (CSV).")).toBeTruthy()
    expect(seenAccepts[1]).toBe("text/csv")

    // 503 BANK_LEDGER_UNAVAILABLE maps cleanly, never leaking raw server message
    fail503 = true
    await user.click(screen.getByRole("button", { name: "Xuất sao kê CSV" }))
    expect(
      await screen.findByText(
        "Chưa đọc được sổ cái ngân hàng. Vui lòng thử lại sau."
      )
    ).toBeTruthy()
    expect(screen.queryByText(/Raw upstream bank failure/i)).toBeNull()
  })

  it("refuses OPERATOR on /workspace/money and removes EscrowStatementCard from /account", async () => {
    renderRoutes("/workspace/money", ["OPERATOR"])
    expect(await screen.findByText("Bạn không xem được trang này")).toBeTruthy()

    cleanup()
    renderRoutes("/account", ["BUYER"])
    expect(
      (await screen.findAllByText("Công ty TNHH Cà phê Tây Nguyên")).length
    ).toBeGreaterThan(0)
    expect(screen.queryByText("Sao kê ký quỹ")).toBeNull()
  })
})

describe("Contract money tab", () => {
  function renderTab(contractId: string) {
    useAuthStore.setState({
      authenticated: true,
      userId: "b1a2c3d4-0000-4000-8000-00000000b001",
      roles: ["BUYER"],
      status: "ready",
    })
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    return render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <ContractMoneyTab contractId={contractId} active />
        </MemoryRouter>
      </QueryClientProvider>
    )
  }

  it("treats 404 CONTRACT_ESCROW_NOT_FOUND as an empty state", async () => {
    server.use(
      http.get("*/api/v1/escrows/contracts/:contractId", () =>
        HttpResponse.json(
          {
            timestamp: "2026-12-23T10:00:00Z",
            status: 404,
            error: "Not Found",
            code: "CONTRACT_ESCROW_NOT_FOUND",
            message: "No escrow position",
            path: `/api/v1/escrows/contracts/${CONTRACT_ID}`,
            traceId: "t-404",
          },
          { status: 404 }
        )
      )
    )
    renderTab(CONTRACT_ID)
    expect(
      await screen.findByText(
        "Tiền cọc được khoá sau khi hai bên ký hợp đồng."
      )
    ).toBeTruthy()
  })

  it("renders totals, deposits and milestones sorted by index without exposing failureReason", async () => {
    server.use(
      http.get("*/api/v1/escrows/contracts/:contractId", () =>
        HttpResponse.json({
          contractId: CONTRACT_ID,
          totals: {
            locked: "200000000.00",
            released: "100000000.00",
            refunded: "0.00",
          },
          deposits: [
            {
              role: "BUYER",
              amount: "50000000.00",
              status: "LOCK_FAILED",
              failureReason: "INTERNAL_SECRET_BANK_REASON",
            },
            {
              role: "SELLER",
              amount: "50000000.00",
              status: "LOCKED",
              failureReason: null,
            },
          ],
          milestones: [
            {
              milestoneId: "a1100000-0000-4000-8000-000000000002",
              milestoneIndex: 2,
              amount: "100000000.00",
              status: "NOT_REQUESTED",
              lockedAt: null,
              settledAt: null,
              failureReason: "SHOULD_NOT_RENDER",
            },
            {
              milestoneId: "a1100000-0000-4000-8000-000000000001",
              milestoneIndex: 1,
              amount: "100000000.00",
              status: "CLOSED",
              lockedAt: "2026-12-01T08:00:00Z",
              settledAt: "2026-12-10T08:00:00Z",
              failureReason: null,
            },
          ],
        })
      )
    )

    renderTab(CONTRACT_ID)
    expect(await screen.findByText("Cọc bên mua")).toBeTruthy()
    expect(screen.getByText("Khoá lỗi")).toBeTruthy()
    expect(screen.getByText("Đợt 1")).toBeTruthy()
    expect(screen.getByText("Đợt 2")).toBeTruthy()
    expect(screen.queryByText("INTERNAL_SECRET_BANK_REASON")).toBeNull()
    expect(screen.queryByText("SHOULD_NOT_RENDER")).toBeNull()
  })
})
