// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { FundingPanel } from "@/features/milestones/components/status-panels"
import { milestoneDetailSchema } from "@/features/milestones/api/milestones"
import { OperatorMilestoneFundingPage } from "@/routes/operator-milestone-funding-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { CONTRACT_ID, initialDetails } from "../src/mocks/bf04-fixtures"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  toast: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
  apiClient: { get: stub.get, post: stub.post },
}))

vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))

vi.mock("@/shared/ui/toast", () => ({ useToast: () => ({ add: stub.toast }) }))

function show(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>{node}</MemoryRouter>
    </QueryClientProvider>
  )
}

beforeEach(() => {
  vi.clearAllMocks()
  if (!navigator.locks) {
    Object.defineProperty(navigator, "locks", {
      configurable: true,
      value: {
        request: async (
          _name: string,
          _opts: unknown,
          cb: (lock: object) => unknown
        ) => cb({}),
      },
    })
  }
  useAuthStore.setState({
    userId: "op-1",
    roles: ["OPERATOR"],
    status: "ready",
    authenticated: true,
  })
})

afterEach(cleanup)

describe("#239 milestone funding failure cure and operator queue", () => {
  it("shows failure reason, active cure deadline, consequence, and OPERATOR retry action", async () => {
    const user = userEvent.setup()
    stub.post.mockResolvedValueOnce({ status: 204 })
    const failed = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.milestoneIndex === 8
      )
    )

    const buyerView = show(<FundingPanel detail={failed} operator={false} />)
    expect(screen.getByText("Tài khoản bên mua không đủ số dư")).toBeDefined()
    expect(screen.getByText("Hạn bên mua khắc phục nộp tiền")).toBeDefined()
    expect(screen.getByText(/quy lỗi bên mua/)).toBeDefined()
    expect(
      screen.queryByRole("button", { name: "Thử khoá lại tiền đợt" })
    ).toBeNull()
    buyerView.unmount()

    show(<FundingPanel detail={failed} operator />)
    await user.click(
      screen.getByRole("button", { name: "Thử khoá lại tiền đợt" })
    )
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post).toHaveBeenCalledWith(
      expect.stringMatching(/\/funding\/retry$/),
      undefined,
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("shows paused cure notice when technical/bank failure pauses the cure window", () => {
    const failed = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.milestoneIndex === 8
      )
    )
    const paused = {
      ...failed,
      fundingCure: {
        ...failed.fundingCure!,
        curePaused: true,
        failureReason: "BANK_UNAVAILABLE",
      },
    }
    show(<FundingPanel detail={paused} operator />)
    expect(screen.getByText("Kết nối ngân hàng đang gián đoạn")).toBeDefined()
    expect(screen.getByText(/Thời hạn khắc phục đang tạm dừng/)).toBeDefined()
  })

  it("renders OPERATOR failed-funding queue linking to milestone detail and blocks non-OPERATOR", async () => {
    stub.get.mockResolvedValueOnce({
      data: {
        content: [
          {
            contractId: CONTRACT_ID,
            milestoneId: "a1100000-0000-4000-8000-000000000008",
            milestoneIndex: 8,
            batchAmount: "950000000.00",
            fundingScheduledDate: "2026-11-25",
            failedAt: "2026-11-26T02:00:00Z",
            cureDeadline: "2099-12-01T02:00:00Z",
            curePaused: false,
            failureReason: "INSUFFICIENT_BALANCE",
          },
        ],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      },
    })

    const opView = show(<OperatorMilestoneFundingPage />)
    expect(
      (await screen.findAllByText("Tài khoản bên mua không đủ số dư")).length
    ).toBeGreaterThan(0)
    const link = screen.getAllByRole("link", { name: "Mở chi tiết đợt" })[0] as HTMLAnchorElement
    expect(link.getAttribute("href")).toBe(
      `/contracts/${CONTRACT_ID}/milestones/a1100000-0000-4000-8000-000000000008`
    )
    opView.unmount()

    useAuthStore.setState({ roles: ["ADMIN"] })
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={["/operations/milestone-funding"]}>
          <Routes>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route
                path="/operations/milestone-funding"
                element={<OperatorMilestoneFundingPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    )
    expect(screen.queryByText("Đợt nộp tiền thất bại")).toBeNull()
  })
})
