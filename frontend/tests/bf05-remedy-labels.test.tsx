// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"
import { RemedyDecisionDetails } from "@/features/contracts/components/remedy-decision"
import { breachReasonLabel } from "@/features/contracts"
import type { RemedyDecision } from "@/features/contracts/api/remedy"
import { BreachCasePanel } from "@/features/milestones/components/breach-case-panel"
import { DisputesPage } from "@/routes/disputes-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { initialBreachCases, initialDetails } from "../src/mocks/bf04-fixtures"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
  apiClient: { get: stub.get, post: vi.fn() },
}))

vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

function renderWithQuery(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>{node}</MemoryRouter>
    </QueryClientProvider>
  )
}

describe("#240 breachReasonCode and SYSTEM decisionSource views", () => {
  it.each([
    ["NON_DELIVERY", "Không giao hàng"],
    ["LATE_DELIVERY", "Giao trễ hạn"],
    ["SHORTFALL", "Giao thiếu"],
    ["FAILURE_TO_RECEIVE", "Không nhận hàng"],
    ["SIDE_SELLING", "Bán hàng cam kết ra ngoài"],
    ["WRONGFUL_REJECTION", "Từ chối hàng không có căn cứ"],
    ["FUNDING_FAILURE", "Không nạp tiền đợt đúng hạn"],
  ] as const)("shows %s and SYSTEM decisionSource in RemedyDecisionDetails", (code, label) => {
    const decision: RemedyDecision = {
      remedyDecisionId: "87b8f263-c01b-480f-8df2-f04a829cea47",
      status: "FINALIZED",
      decisionSource: "SYSTEM",
      finalBreachingRole:
        code === "FUNDING_FAILURE" ||
        code === "FAILURE_TO_RECEIVE" ||
        code === "WRONGFUL_REJECTION"
          ? "BUYER"
          : "SELLER",
      breachReasonCode: code,
      qualityDisposition: null,
      penaltyAmount: "57000000.00",
      penaltyDebtAmount: "0.00",
      inspectionFeeParty: null,
      settledMilestoneCount: 1,
      createdAt: "2026-11-30T01:00:00Z",
      finalizedAt: "2026-11-30T01:00:00Z",
      remedyLegs: [],
    }
    renderWithQuery(<RemedyDecisionDetails decision={decision} />)
    expect(screen.getByText("Hệ thống tự kết luận (quá hạn)")).toBeDefined()
    expect(screen.getByText(label)).toBeDefined()
    expect(new RegExp(`Quyết định quy lỗi tự động.*${label}`).test(document.body.textContent ?? "")).toBe(true)
  })

  it("shows breachReasonCode label in BreachCasePanel without mislabeling as quality", async () => {
    useAuthStore.setState({
      userId: "seller-1",
      roles: ["SELLER"],
      status: "ready",
      authenticated: true,
    })
    const detail = initialDetails().find((item) => item.milestone.milestoneIndex === 9)!
    const baseCase = initialBreachCases().find(
      (item) => item.breachCaseId === detail.breachCaseId
    )!
    const lateDeliveryCase = {
      ...baseCase,
      breachReasonCode: "LATE_DELIVERY",
      computedResolution: null,
    }
    stub.get.mockResolvedValueOnce({ data: lateDeliveryCase })

    renderWithQuery(
      <BreachCasePanel detail={detail as never} role="SELLER" canAct={false} />
    )
    expect(await screen.findByText("Giao trễ hạn")).toBeDefined()
  })

  it("shows breachReasonCode label in DisputesPage without mislabeling as quality", async () => {
    const detail = initialDetails().find((item) => item.milestone.milestoneIndex === 9)!
    const baseCase = initialBreachCases().find(
      (item) => item.breachCaseId === detail.breachCaseId
    )!
    const lateDeliveryCase = {
      ...baseCase,
      breachReasonCode: "LATE_DELIVERY",
      computedResolution: null,
    }
    useAuthStore.setState({
      userId: "arb-1",
      roles: ["ARBITRATOR"],
      status: "ready",
      authenticated: true,
    })
    stub.get.mockResolvedValueOnce({
      data: {
        content: [lateDeliveryCase],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      },
    })
    renderWithQuery(<DisputesPage />)
    expect(
      (await screen.findAllByText(breachReasonLabel("LATE_DELIVERY"))).length
    ).toBeGreaterThan(0)
  })
})
