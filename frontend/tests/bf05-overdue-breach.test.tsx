// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"
import { ResolutionReview } from "@/features/arbitration/components/resolution-review"
import { BreachCasePanel } from "@/features/milestones/components/breach-case-panel"
import { OverdueBreachPanel } from "@/features/milestones/components/overdue-breach-panel"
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
})
