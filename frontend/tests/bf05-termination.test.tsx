// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { TerminationPanel } from "@/features/contracts/components/termination-panel"
import type { Contract } from "@/features/contracts/types/contract"
import { useAuthStore } from "@/shared/auth/auth-store"

const stub = vi.hoisted(() => ({
  post: vi.fn(),
  toast: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
  apiClient: { post: stub.post },
}))

vi.mock("@/shared/ui/toast", () => ({ useToast: () => ({ add: stub.toast }) }))

function makeContract(overrides: Partial<Contract> = {}): Contract {
  return {
    id: "c0ffee05-2026-4142-8000-000000000242",
    listingId: "1157e000-0000-4000-8000-000000000001",
    buyerId: "buyer-1",
    sellerId: "seller-1",
    status: "ACTIVE",
    generation: "coffee",
    terms: {},
    hash: "a".repeat(64),
    milestones: [
      {
        milestoneId: "m-1",
        milestoneIndex: 1,
        status: "SETTLED",
        fundingStatus: "LOCKED",
        fundingScheduledDate: "2026-11-01",
        committedQuantity: 10000,
        batchAmount: "950000000.00",
        effectiveUnitPrice: "95000.00",
        acceptedPriceAdjustment: null,
        expectedDeliveryDate: "2026-11-10",
        graceDays: 2,
        fundingDelayBusinessDays: 0,
        effectiveDeliveryDeadline: "2026-11-12",
      },
      {
        milestoneId: "m-2",
        milestoneIndex: 2,
        status: "IN_PROGRESS",
        fundingStatus: "LOCKED",
        fundingScheduledDate: "2026-11-20",
        committedQuantity: 10000,
        batchAmount: "950000000.00",
        effectiveUnitPrice: "95000.00",
        acceptedPriceAdjustment: null,
        expectedDeliveryDate: "2026-12-01",
        graceDays: 2,
        fundingDelayBusinessDays: 0,
        effectiveDeliveryDeadline: "2026-12-03",
      },
    ],
    mutualTerminationProposalsUsed: { BUYER: 0, SELLER: 0 },
    terminationRights: [],
    ...overrides,
  }
}

function show(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const invalidateSpy = vi.spyOn(client, "invalidateQueries")
  const view = render(<QueryClientProvider client={client}>{node}</QueryClientProvider>)
  return { ...view, invalidateSpy }
}

beforeEach(() => {
  vi.clearAllMocks()
  useAuthStore.setState({
    userId: "buyer-1",
    roles: ["BUYER"],
    status: "ready",
    authenticated: true,
  })
})

afterEach(cleanup)

describe("#242 contract termination panel", () => {
  it("lets BUYER propose mutual termination and SELLER confirm counterparty proposal", async () => {
    const user = userEvent.setup()
    stub.post.mockResolvedValue({ status: 204 })

    const first = show(<TerminationPanel contract={makeContract()} />)
    await user.click(
      screen.getByRole("button", { name: "Đề nghị chấm dứt theo thoả thuận" })
    )
    expect(screen.getByText(/không bên nào bị phạt vi phạm/i)).toBeDefined()
    await user.click(screen.getByRole("button", { name: "Gửi đề nghị" }))
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post).toHaveBeenCalledWith(
      expect.stringMatching(/\/termination\/mutual\/propose$/),
      undefined,
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
    first.unmount()

    useAuthStore.setState({ userId: "seller-1", roles: ["SELLER"] })
    show(
      <TerminationPanel
        contract={makeContract({
          mutualTerminationProposal: {
            proposedBy: "BUYER",
            proposedAt: "2026-11-30T01:00:00Z",
            expiresAt: "2099-12-05T01:00:00Z",
          },
          mutualTerminationProposalsUsed: { BUYER: 1, SELLER: 0 },
        })}
      />
    )
    await user.click(
      screen.getByRole("button", { name: "Xác nhận chấm dứt theo thoả thuận" })
    )
    await user.click(screen.getByRole("button", { name: "Xác nhận chấm dứt" }))
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(2))
    expect(stub.post).toHaveBeenNthCalledWith(
      2,
      expect.stringMatching(/\/termination\/mutual\/confirm$/),
      undefined,
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("allows only the injured party to execute breach termination with consequence ack", async () => {
    const user = userEvent.setup()
    stub.post.mockResolvedValueOnce({ status: 204 })
    const right = {
      attributionDecisionId: "ad000000-0000-4000-8000-000000000242",
      breachCaseId: null,
      holderRole: "SELLER" as const,
      breachReasonCode: "FUNDING_FAILURE",
      expiresAt: "2099-12-03T01:00:00Z",
      blocked: false,
    }
    const contract = makeContract({ terminationRights: [right] })

    // Buyer (breaching party) does not see the execute button.
    const buyerView = show(<TerminationPanel contract={contract} />)
    expect(screen.queryByRole("button", { name: "Chấm dứt do vi phạm" })).toBeNull()
    expect(screen.getByText(/Bên kia đang có quyền chấm dứt/i)).toBeDefined()
    buyerView.unmount()

    // Seller (injured party) confirms financial consequences and executes.
    useAuthStore.setState({ userId: "seller-1", roles: ["SELLER"] })
    show(<TerminationPanel contract={contract} />)
    await user.click(screen.getByRole("button", { name: "Chấm dứt do vi phạm" }))
    const confirmBtn = screen.getByRole("button", { name: "Thực hiện chấm dứt" })
    expect((confirmBtn as HTMLButtonElement).disabled).toBe(true)
    await user.click(
      screen.getByText(/Tôi hiểu hậu quả tiền và muốn chấm dứt hợp đồng do vi phạm/)
    )
    expect((confirmBtn as HTMLButtonElement).disabled).toBe(false)
    await user.click(confirmBtn)
    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post).toHaveBeenCalledWith(
      expect.stringMatching(/\/termination\/execute$/),
      {
        terminationType: "TERMINATION_FOR_BREACH",
        attributionDecisionId: right.attributionDecisionId,
        breachCaseId: null,
      },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("disables termination actions during milestone delivery and refetches on 409", async () => {
    const user = userEvent.setup()
    const inDelivery = makeContract()
    inDelivery.milestones[1]!.status = "SELLER_WEIGHED"
    const first = show(<TerminationPanel contract={inDelivery} />)
    expect(
      (screen.getByRole("button", { name: "Đề nghị chấm dứt theo thoả thuận" }) as HTMLButtonElement)
        .disabled
    ).toBe(true)
    first.unmount()

    stub.post.mockRejectedValueOnce({
      isAxiosError: true,
      response: {
        status: 409,
        data: { status: 409, code: "MILESTONE_DELIVERY_IN_PROGRESS" },
      },
    })
    const { invalidateSpy } = show(<TerminationPanel contract={makeContract()} />)
    await user.click(
      screen.getByRole("button", { name: "Đề nghị chấm dứt theo thoả thuận" })
    )
    await user.click(screen.getByRole("button", { name: "Gửi đề nghị" }))
    expect((await screen.findByRole("alert")).textContent).toContain("đợt giao hàng dở dang")
    expect(invalidateSpy).toHaveBeenCalled()
  })

  it("hides termination panel once terminalDecision is recorded or for ARBITRATOR", () => {
    const terminating = makeContract({
      terminalDecision: {
        targetStatus: "TERMINATED",
        moneyCleared: false,
        remedyDecision: {
          remedyDecisionId: "87b8f263-c01b-480f-8df2-f04a829cea47",
          status: "FINALIZED",
          decisionSource: "MUTUAL",
          finalBreachingRole: null,
          breachReasonCode: "MUTUAL_EXIT",
          qualityDisposition: null,
          penaltyAmount: "0.00",
          penaltyDebtAmount: "0.00",
          inspectionFeeParty: null,
          settledMilestoneCount: 1,
          createdAt: "2026-11-30T01:00:00Z",
          finalizedAt: "2026-11-30T01:00:00Z",
          remedyLegs: [],
        },
      },
    })
    const view1 = show(<TerminationPanel contract={terminating} />)
    expect(screen.queryByText("Chấm dứt hợp đồng")).toBeNull()
    view1.unmount()

    useAuthStore.setState({ userId: "arb-1", roles: ["ARBITRATOR"] })
    show(<TerminationPanel contract={makeContract()} />)
    expect(screen.queryByText("Chấm dứt hợp đồng")).toBeNull()
  })
})
