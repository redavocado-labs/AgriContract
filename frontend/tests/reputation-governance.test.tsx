// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  ArbitratorReputationWorkbench,
  OperatorReputationWorkbench,
} from "@/features/reputation"
import { ArbitratorReputationPage } from "@/routes/arbitrator-reputation-page"
import { OperatorReputationPage } from "@/routes/operator-reputation-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "33333333-3333-4333-8333-333333333333",
  apiClient: {
    get: stub.get,
    post: stub.post,
  },
}))

vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => (
    <>{children}</>
  ),
}))

function wrap(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>{node}</QueryClientProvider>
    </ToastProvider>
  )
}

beforeEach(() => {
  stub.get.mockReset()
  stub.post.mockReset()
})
afterEach(cleanup)

describe("Reputation maker-checker screens (R1 & R2)", () => {
  it("Screen R1: OPERATOR proposes UNLOCK_EARLY and CLEAR_ELEVATED_RISK, sees pending status and my proposals", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "op-1",
      roles: ["OPERATOR"],
      status: "ready",
    })

    stub.get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/admin/reputation/locks") {
        return {
          data: {
            content: [
              {
                lockEntryId: "lock-1",
                userId: "seller-1",
                penalizedRole: "SELLER",
                lockedAt: "2026-11-20T04:00:00Z",
                lockedUntil: "2026-12-20T04:00:00Z",
                remedyDecisionId: "rem-1",
                pendingActionId: null,
              },
              {
                lockEntryId: "lock-2",
                userId: "buyer-1",
                penalizedRole: "BUYER",
                lockedAt: "2026-11-20T04:00:00Z",
                lockedUntil: "2026-12-20T04:00:00Z",
                remedyDecisionId: null,
                pendingActionId: "act-pending",
              },
            ],
            page: 0,
            size: 20,
            totalElements: 2,
          },
        }
      }
      if (url === "/api/v1/admin/reputation/elevated-risk-pairs") {
        return {
          data: {
            content: [
              {
                buyerId: "buyer-9",
                sellerId: "seller-9",
                firstDetectedAt: "2026-10-01T02:00:00Z",
                lastDetectedAt: "2026-11-28T02:00:00Z",
                reviewDueAt: "2027-05-28T02:00:00Z",
                contractCount: 4,
                pendingActionId: null,
              },
            ],
            page: 0,
            size: 20,
            totalElements: 1,
          },
        }
      }
      return {
        data: {
          content: [
            {
              actionId: "act-1",
              actionType: "UNLOCK_EARLY",
              lockEntryId: "lock-1",
              targetUserId: "seller-1",
              buyerId: null,
              sellerId: null,
              reason: "Đã khắc phục đủ hàng",
              proposedBy: "op-1",
              proposedAt: "2026-11-29T07:00:00Z",
              status: "PROPOSED",
              decidedBy: null,
              decidedAt: null,
              decisionNote: null,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
        },
      }
    })
    stub.post.mockResolvedValue({
      data: {
        actionId: "act-new",
        actionType: "UNLOCK_EARLY",
        lockEntryId: "lock-1",
        targetUserId: "seller-1",
        buyerId: null,
        sellerId: null,
        reason: "Đã khắc phục đủ hàng",
        proposedBy: "op-1",
        proposedAt: "2026-11-30T00:00:00Z",
        status: "PROPOSED",
        decidedBy: null,
        decidedAt: null,
        decisionNote: null,
      },
    })

    wrap(<OperatorReputationWorkbench />)

    expect(await screen.findAllByText("Đang chờ duyệt")).toBeTruthy()
    await user.click(screen.getAllByRole("button", { name: "Đề xuất gỡ sớm" })[0]!)
    await user.type(screen.getByLabelText(/Lý do đề xuất/), "Đã khắc phục đủ hàng")
    await user.click(screen.getByRole("button", { name: "Gửi đề xuất gỡ sớm" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/reputation/actions/propose",
        {
          actionType: "UNLOCK_EARLY",
          lockEntryId: "lock-1",
          reason: "Đã khắc phục đủ hàng",
        },
        expect.any(Object)
      )
    })

    await user.click(screen.getByRole("tab", { name: "Cặp rủi ro AML" }))
    await user.click(
      (await screen.findAllByRole("button", { name: "Đề xuất gỡ cờ" }))[0]!
    )
    await user.type(screen.getByLabelText(/Lý do đề xuất/), "Giao dịch nông sản thật")
    await user.click(screen.getByRole("button", { name: "Gửi đề xuất gỡ cờ" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/reputation/actions/propose",
        {
          actionType: "CLEAR_ELEVATED_RISK",
          buyerId: "buyer-9",
          sellerId: "seller-9",
          reason: "Giao dịch nông sản thật",
        },
        expect.any(Object)
      )
    })

    await user.click(screen.getByRole("tab", { name: "Đề xuất của tôi" }))
    expect(await screen.findAllByText("Đã khắc phục đủ hàng")).toBeTruthy()
  })

  it("Screen R2: ARBITRATOR approves with required note and maps 403 self-decision refusal", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "arb-1",
      roles: ["ARBITRATOR"],
      status: "ready",
    })

    stub.get.mockResolvedValue({
      data: {
        content: [
          {
            actionId: "act-1",
            actionType: "CLEAR_ELEVATED_RISK",
            lockEntryId: null,
            targetUserId: null,
            buyerId: "buyer-9",
            sellerId: "seller-9",
            reason: "Đã đối soát hoá đơn",
            proposedBy: "arb-1",
            proposedAt: "2026-11-29T07:00:00Z",
            status: "PROPOSED",
            decidedBy: null,
            decidedAt: null,
            decisionNote: null,
          },
        ],
        page: 0,
        size: 20,
        totalElements: 1,
      },
    })
    stub.post
      .mockRejectedValueOnce({
        isAxiosError: true,
        response: {
          status: 403,
          data: { status: 403, code: "SELF_DECISION_FORBIDDEN" },
        },
      })
      .mockResolvedValueOnce({ status: 204 })

    wrap(<ArbitratorReputationWorkbench />)

    await user.click(await screen.findByRole("button", { name: "Duyệt đề xuất" }))
    const submit = screen.getByRole("button", { name: "Xác nhận duyệt" })
    expect((submit as HTMLButtonElement).disabled).toBe(true)

    await user.type(screen.getByLabelText(/Ghi chú quyết định/), "Đồng ý gỡ")
    await user.click(submit)

    expect(
      await screen.findByText("Bạn không thể duyệt đề xuất do chính mình tạo")
    ).toBeTruthy()

    await user.click(screen.getByRole("button", { name: "Xác nhận duyệt" }))
    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/reputation/actions/act-1/approve",
        { note: "Đồng ý gỡ" },
        expect.any(Object)
      )
    })
  })

  it("enforces role guards on reputation routes (no BUYER/SELLER/ADMIN fallback)", () => {
    for (const role of ["BUYER", "SELLER", "ADMIN"] as const) {
      useAuthStore.setState({
        authenticated: true,
        userId: "u-test",
        roles: [role],
        status: "ready",
      })
      const client = new QueryClient({
        defaultOptions: { queries: { retry: false } },
      })
      const view = render(
        <ToastProvider>
          <QueryClientProvider client={client}>
            <MemoryRouter initialEntries={["/operations/reputation"]}>
              <Routes>
                <Route element={<RequireRole roles={["OPERATOR"]} />}>
                  <Route
                    path="/operations/reputation"
                    element={<OperatorReputationPage />}
                  />
                </Route>
                <Route element={<RequireRole roles={["ARBITRATOR"]} />}>
                  <Route
                    path="/disputes/reputation-actions"
                    element={<ArbitratorReputationPage />}
                  />
                </Route>
              </Routes>
            </MemoryRouter>
          </QueryClientProvider>
        </ToastProvider>
      )
      expect(screen.getByText(/chưa có vai trò phù hợp/i)).toBeTruthy()
      view.unmount()
    }
  })
})
