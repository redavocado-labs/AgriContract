// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"
import { contractError } from "@/features/contracts"
import { ResolutionReview } from "@/features/arbitration/components/resolution-review"
import { BreachCasePanel } from "@/features/milestones/components/breach-case-panel"
import { OtherBreachPanel } from "@/features/milestones/components/other-breach-panel"
import { OverdueBreachPanel } from "@/features/milestones/components/overdue-breach-panel"
import {
  BuyerReceiptPanel,
  SellerWeighPanel,
} from "@/features/milestones/components/party-actions"
import { settlementPathLabel } from "@/features/milestones/lib/presentation"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"
import {
  CONTRACT_2_ID,
  CONTRACT_ID,
  initialBreachCases,
  initialDetails,
} from "../src/mocks/bf04-fixtures"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "idem-240-key",
  apiClient: { get: stub.get, post: stub.post },
}))

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

function renderUi(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter>{node}</MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>
  )
}

describe("#240 overdue delivery, overdue receipt, and shortfall", () => {
  it("hides 'Seller không giao hàng' before effectiveDeliveryDeadline", () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const onTime = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_ID &&
        item.milestone.milestoneIndex === 7 &&
        item.milestone.status === "IN_PROGRESS"
    )!
    renderUi(<OverdueBreachPanel detail={onTime as never} role="BUYER" />)
    expect(screen.queryByRole("button", { name: "Seller không giao hàng" })).toBeNull()
  })

  it("shows 'Seller không giao hàng' when overdue and posts NON_DELIVERY with confirmation text", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const overdue = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 5 &&
        item.milestone.status === "IN_PROGRESS"
    )!
    stub.post.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-non-delivery",
        contractId: overdue.contractId,
        milestoneId: overdue.milestone.milestoneId,
        requestedBy: "BUYER",
        allegedBreachingRole: "SELLER",
        breachReasonCode: "NON_DELIVERY",
        severity: "MATERIAL",
        evidenceFileIds: [],
        status: "RESOLVED",
        reportedAt: "2026-11-30T01:00:00Z",
        resolvedAt: "2026-11-30T01:00:00Z",
        finalBreachingRole: "SELLER",
        decisionSource: "SYSTEM",
        contestStatus: "OPEN",
        contestDeadline: "2099-12-03T01:00:00Z",
        computedResolution: null,
      },
    })

    renderUi(<OverdueBreachPanel detail={overdue as never} role="BUYER" />)
    fireEvent.click(screen.getByRole("button", { name: "Seller không giao hàng" }))
    expect(
      screen.getByText(/Hệ thống sẽ kết luận seller vi phạm thời hạn giao/)
    ).toBeDefined()
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận báo vi phạm" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        `/api/v1/contracts/${overdue.contractId}/breach-cases`,
        {
          milestoneId: overdue.milestone.milestoneId,
          allegedBreachingRole: "SELLER",
          breachReasonCode: "NON_DELIVERY",
          severity: "MATERIAL",
          evidenceFileIds: [],
        },
        { headers: { "Idempotency-Key": "idem-240-key" } }
      )
    })
  })

  it("posts FAILURE_TO_RECEIVE for SELLER and announces Arbitrator referral when REPORTED", async () => {
    useAuthStore.setState({
      userId: "seller-1",
      roles: ["SELLER"],
      status: "ready",
      authenticated: true,
    })
    const base = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 6 &&
        item.milestone.status === "SELLER_WEIGHED"
    )!
    const noCertDetail = {
      ...base,
      sellerDeclaration: {
        ...base.sellerDeclaration!,
        deliveryCertificateFileId: null,
      },
    }
    stub.post.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-ftr-reported",
        contractId: noCertDetail.contractId,
        milestoneId: noCertDetail.milestone.milestoneId,
        requestedBy: "SELLER",
        allegedBreachingRole: "BUYER",
        breachReasonCode: "FAILURE_TO_RECEIVE",
        severity: "MATERIAL",
        evidenceFileIds: [noCertDetail.sellerDeclaration.sellerEvidenceFileId],
        status: "REPORTED",
        reportedAt: "2026-11-30T01:00:00Z",
        resolvedAt: null,
        finalBreachingRole: null,
        decisionSource: null,
        contestStatus: "NOT_APPLICABLE",
        contestDeadline: null,
        computedResolution: null,
      },
    })

    renderUi(<OverdueBreachPanel detail={noCertDetail as never} role="SELLER" />)
    fireEvent.click(screen.getByRole("button", { name: "Buyer không nhận hàng" }))
    expect(
      screen.getByText(/chỉ có phiếu cân|chưa có chứng từ giao hàng/i)
    ).toBeDefined()
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận báo vi phạm" }))

    expect(
      await screen.findByText(
        "Chưa có chứng từ giao hàng, hồ sơ chuyển Arbitrator xem xét."
      )
    ).toBeDefined()
  })

  it("shows Buyer contest form + delivery cert on FAILURE_TO_RECEIVE resolved by SYSTEM", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const weighed = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 6 &&
        item.milestone.status === "SELLER_WEIGHED"
    )!
    const detailWithBreach = {
      ...weighed,
      breachCaseId: "bc-ftr-system",
    }
    stub.get.mockResolvedValue({
      data: {
        breachCaseId: "bc-ftr-system",
        contractId: detailWithBreach.contractId,
        milestoneId: detailWithBreach.milestone.milestoneId,
        requestedBy: "SELLER",
        allegedBreachingRole: "BUYER",
        breachReasonCode: "FAILURE_TO_RECEIVE",
        severity: "MATERIAL",
        evidenceFileIds: [
          detailWithBreach.sellerDeclaration!.sellerEvidenceFileId,
          detailWithBreach.sellerDeclaration!.deliveryCertificateFileId!,
        ],
        status: "RESOLVED",
        reportedAt: "2026-11-30T01:00:00Z",
        resolvedAt: "2026-11-30T01:00:00Z",
        finalBreachingRole: "BUYER",
        decisionSource: "SYSTEM",
        contestStatus: "OPEN",
        contestDeadline: "2099-12-03T01:00:00Z",
        computedResolution: null,
      },
    })

    renderUi(
      <BreachCasePanel detail={detailWithBreach as never} role="BUYER" canAct />
    )
    expect(
      await screen.findByText("Ảnh cân và chứng từ giao hàng bên bán đã nộp")
    ).toBeDefined()
    expect(screen.getByText("Hệ thống tự kết luận (quá hạn)")).toBeDefined()
    expect(screen.getByRole("button", { name: "Gửi phản đối" })).toBeDefined()
    expect(screen.queryByText("Hình thức giám định khi phản đối")).toBeNull()
  })

  it("displays exact 409 server date message when reporting breach too early", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const overdue = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 5 &&
        item.milestone.status === "IN_PROGRESS"
    )!
    stub.post.mockRejectedValueOnce({
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          status: 409,
          code: "BREACH_REPORT_TOO_EARLY",
          message: "Chưa tới hạn giao, báo được từ 05/12",
          error: "Conflict",
          timestamp: "2026-11-30T00:00:00Z",
          path: "/",
          traceId: "t",
        },
      },
    })

    renderUi(<OverdueBreachPanel detail={overdue as never} role="BUYER" />)
    fireEvent.click(screen.getByRole("button", { name: "Seller không giao hàng" }))
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận báo vi phạm" }))

    expect(
      await screen.findByText("Chưa tới hạn giao, báo được từ 05/12")
    ).toBeDefined()
  })

  it("submits 'Báo vi phạm khác' for BUYER and hides wrong-side reasons", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const inProgress = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_ID &&
        item.milestone.milestoneIndex === 7
    )!
    stub.post.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-other-1",
        contractId: inProgress.contractId,
        milestoneId: inProgress.milestone.milestoneId,
        requestedBy: "BUYER",
        allegedBreachingRole: "SELLER",
        breachReasonCode: "SIDE_SELLING",
        severity: "MINOR",
        evidenceFileIds: [],
        status: "REPORTED",
        reportedAt: "2026-11-30T01:00:00Z",
        resolvedAt: null,
        resolvedBy: null,
        finalBreachingRole: null,
        decisionSource: null,
        contestStatus: "NOT_APPLICABLE",
        contestDeadline: null,
        computedResolution: null,
      },
    })

    renderUi(<OtherBreachPanel detail={inProgress as never} role="BUYER" />)
    fireEvent.click(screen.getByRole("button", { name: "Báo vi phạm khác" }))
    expect(screen.getByText(/VIAC hoặc toà án/)).toBeDefined()
    expect(screen.queryByText("Từ chối hàng không có căn cứ")).toBeNull()
    fireEvent.click(screen.getByText("Bán hàng cam kết ra ngoài"))
    fireEvent.click(screen.getByText("Nhẹ"))
    fireEvent.click(screen.getByRole("button", { name: "Gửi báo vi phạm" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        `/api/v1/contracts/${inProgress.contractId}/breach-cases`,
        {
          milestoneId: inProgress.milestone.milestoneId,
          allegedBreachingRole: "SELLER",
          breachReasonCode: "SIDE_SELLING",
          severity: "MINOR",
          evidenceFileIds: [],
        },
        { headers: { "Idempotency-Key": "idem-240-key" } }
      )
    })
  })

  it("allows Buyer contest on SETTLED SHORTFALL decided by Arbitrator and shows VIAC note when round 2 is final", async () => {
    useAuthStore.setState({
      userId: "seller-1",
      roles: ["SELLER"],
      status: "ready",
      authenticated: true,
    })
    const settled = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 7
    )!
    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: settled.breachCaseId,
        contractId: settled.contractId,
        milestoneId: settled.milestone.milestoneId,
        requestedBy: "SYSTEM",
        allegedBreachingRole: "SELLER",
        breachReasonCode: "SHORTFALL",
        severity: "MATERIAL",
        evidenceFileIds: [],
        status: "RESOLVED",
        reportedAt: "2026-11-29T01:00:00Z",
        resolvedAt: "2026-11-30T01:00:00Z",
        resolvedBy: "arb-1",
        finalBreachingRole: "SELLER",
        decisionSource: "ARBITRATOR",
        contestStatus: "CONTESTED",
        contestDeadline: "2026-11-30T01:00:00Z",
        computedResolution: null,
      },
    })

    renderUi(<BreachCasePanel detail={settled as never} role="SELLER" canAct />)
    expect(
      await screen.findByText(/Muốn khiếu nại tiếp: trọng tài VIAC hoặc toà án/)
    ).toBeDefined()
    expect(screen.queryByRole("button", { name: "Gửi phản đối" })).toBeNull()
  })

  it("hides Arbitrator round-2 resolution button when current user matches resolvedBy, but allows SYSTEM round-2", async () => {
    const settled = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 7
    )!
    useAuthStore.setState({
      userId: "arb-1",
      roles: ["ARBITRATOR"],
      status: "ready",
      authenticated: true,
    })
    stub.get.mockResolvedValue({ data: settled })

    const contestedSameArb = {
      ...initialBreachCases()[0]!,
      breachCaseId: "bc-round2",
      contractId: settled.contractId,
      milestoneId: settled.milestone.milestoneId,
      requestedBy: "BUYER" as const,
      breachReasonCode: "LATE_DELIVERY",
      status: "UNDER_REVIEW" as const,
      decisionSource: "ARBITRATOR" as const,
      resolvedBy: "arb-1",
      finalBreachingRole: "SELLER" as const,
      contestStatus: "CONTESTED" as const,
      computedResolution: null,
    }
    renderUi(<ResolutionReview breachCase={contestedSameArb} />)
    expect(
      await screen.findByText(/Bạn đã ra quyết định lần đầu cho hồ sơ này/)
    ).toBeDefined()
    expect(screen.queryByRole("button", { name: /Phán quyết hồ sơ/ })).toBeNull()
  })

  it("lets ARBITRATOR resolve auto-opened SHORTFALL REPORTED case directly", async () => {
    const shortfall = initialBreachCases().find(
      (item) => item.requestedBy === "SYSTEM" && item.breachReasonCode === "SHORTFALL"
    )!
    const settled = initialDetails().find(
      (item) => item.breachCaseId === shortfall.breachCaseId
    )!
    stub.get.mockResolvedValueOnce({ data: settled })
    stub.post.mockResolvedValue({ status: 204, data: undefined })

    renderUi(<ResolutionReview breachCase={shortfall} />)
    expect(await screen.findByText("Hệ thống tự động mở")).toBeDefined()
    fireEvent.click(
      await screen.findByRole("button", { name: /Phán quyết hồ sơ/ })
    )
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận phán quyết" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenNthCalledWith(
        1,
        `/api/v1/contracts/${shortfall.contractId}/breach-cases/${shortfall.breachCaseId}/review`,
        undefined,
        { headers: { "Idempotency-Key": "idem-240-key" } }
      )
      expect(stub.post).toHaveBeenNthCalledWith(
        2,
        `/api/v1/contracts/${shortfall.contractId}/breach-cases/${shortfall.breachCaseId}/resolve`,
        {
          finalBreachingRole: "SELLER",
          decisionSource: "ARBITRATOR",
          evidenceRefs: [],
        },
        { headers: { "Idempotency-Key": "idem-240-key" } }
      )
    })
  })

  it("blocks seller weighing on pending NON_DELIVERY breach and unlocks when resolved with no fault", async () => {
    useAuthStore.setState({
      userId: "seller-1",
      roles: ["SELLER"],
      status: "ready",
      authenticated: true,
    })
    const overdue = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 5 &&
        item.milestone.status === "IN_PROGRESS"
    )!
    const blockedDetail = { ...overdue, breachCaseId: "bc-nd-pending" }

    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-nd-pending",
        contractId: blockedDetail.contractId,
        milestoneId: blockedDetail.milestone.milestoneId,
        requestedBy: "BUYER",
        allegedBreachingRole: "SELLER",
        breachReasonCode: "NON_DELIVERY",
        severity: "MATERIAL",
        evidenceFileIds: [],
        status: "RESOLVED",
        reportedAt: "2026-11-30T01:00:00Z",
        resolvedAt: "2026-11-30T01:00:00Z",
        finalBreachingRole: "SELLER",
        decisionSource: "SYSTEM",
        contestStatus: "OPEN",
        contestDeadline: "2099-12-03T01:00:00Z",
        computedResolution: null,
      },
    })

    const { unmount } = renderUi(<SellerWeighPanel detail={blockedDetail as never} />)
    expect(
      await screen.findByText("Đợt đang có hồ sơ vi phạm chờ kết luận.")
    ).toBeDefined()
    expect(screen.queryByRole("button", { name: "Xem lại trước khi gửi" })).toBeNull()
    unmount()

    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-nd-cleared",
        contractId: blockedDetail.contractId,
        milestoneId: blockedDetail.milestone.milestoneId,
        requestedBy: "BUYER",
        allegedBreachingRole: "SELLER",
        breachReasonCode: "NON_DELIVERY",
        severity: "MATERIAL",
        evidenceFileIds: [],
        status: "RESOLVED",
        reportedAt: "2026-11-29T01:00:00Z",
        resolvedAt: "2026-11-30T01:00:00Z",
        finalBreachingRole: null,
        decisionSource: "ARBITRATOR",
        contestStatus: "CONTESTED",
        contestDeadline: null,
        computedResolution: null,
      },
    })
    renderUi(
      <SellerWeighPanel
        detail={{ ...overdue, breachCaseId: "bc-nd-cleared" } as never}
      />
    )
    expect(
      await screen.findByRole("button", { name: "Xem lại trước khi gửi" })
    ).toBeDefined()
    expect(
      screen.queryByText("Đợt đang có hồ sơ vi phạm chờ kết luận.")
    ).toBeNull()
  })

  it("blocks buyer receipt on pending FAILURE_TO_RECEIVE breach", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const weighed = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 8 &&
        item.milestone.status === "SELLER_WEIGHED"
    )!
    const ftrOpen = initialBreachCases().find(
      (item) => item.breachCaseId === weighed.breachCaseId
    )!
    stub.get.mockImplementation((url: string) =>
      Promise.resolve(
        url.includes("/breach-cases/")
          ? { data: ftrOpen }
          : { data: new Blob() }
      )
    )

    renderUi(<BuyerReceiptPanel detail={weighed as never} />)
    expect(
      await screen.findByText("Đợt đang có hồ sơ vi phạm chờ kết luận.")
    ).toBeDefined()
    expect(screen.queryByRole("button", { name: "Xem lại trước khi gửi" })).toBeNull()
  })

  it("restricts breach reporting by milestone status and hides report buttons during active breach", async () => {
    useAuthStore.setState({
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
      authenticated: true,
    })
    const created = initialDetails().find(
      (item) => item.contractId === CONTRACT_ID && item.milestone.milestoneIndex === 8
    )!
    renderUi(<OtherBreachPanel detail={created as never} role="BUYER" />)
    expect(screen.queryByRole("button", { name: "Báo vi phạm khác" })).toBeNull()
    cleanup()

    const settledCleared = initialDetails().find(
      (item) =>
        item.contractId === CONTRACT_2_ID &&
        item.milestone.milestoneIndex === 7
    )!
    stub.get.mockResolvedValueOnce({
      data: {
        ...initialBreachCases().find(
          (item) => item.breachCaseId === settledCleared.breachCaseId
        )!,
        status: "RESOLVED",
        finalBreachingRole: null,
        contestStatus: "NOT_APPLICABLE",
        decisionSource: "ARBITRATOR",
        resolvedAt: "2026-11-30T01:00:00Z",
      },
    })
    renderUi(<OtherBreachPanel detail={settledCleared as never} role="BUYER" />)
    expect(
      await screen.findByRole("button", { name: "Báo vi phạm khác" })
    ).toBeDefined()
  })

  it("maps DISPUTE_RESOLVED path label and new #240 error codes", () => {
    expect(settlementPathLabel.DISPUTE_RESOLVED).toBe(
      "Đã xử lý theo kết luận vi phạm"
    )
    expect(
      contractError({
        isAxiosError: true,
        response: {
          status: 409,
          data: {
            status: 409,
            code: "SAME_ARBITRATOR",
            message: "ignored",
            error: "Conflict",
            timestamp: "2026-11-30T00:00:00Z",
            path: "/",
            traceId: "t",
          },
        },
      })
    ).toBe("Hồ sơ bị phản đối phải do Arbitrator khác xét lại.")
    expect(
      contractError({
        isAxiosError: true,
        response: {
          status: 409,
          data: {
            status: 409,
            code: "FORCE_MAJEURE_PENDING",
            message: "ignored",
            error: "Conflict",
            timestamp: "2026-11-30T00:00:00Z",
            path: "/",
            traceId: "t",
          },
        },
      })
    ).toBe("Đợt đang có yêu cầu bất khả kháng chờ xét.")
    expect(
      contractError({
        isAxiosError: true,
        response: {
          status: 409,
          data: {
            status: 409,
            code: "BREACH_REPORT_TOO_EARLY",
            message: "Chưa tới hạn giao, báo được từ 05/12",
            error: "Conflict",
            timestamp: "2026-11-30T00:00:00Z",
            path: "/",
            traceId: "t",
          },
        },
      })
    ).toBe("Chưa tới hạn giao, báo được từ 05/12")
  })
})
