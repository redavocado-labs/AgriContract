// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { contractError } from "@/features/contracts"
import {
  ForceMajeureClaimPanel,
  ForceMajeureReviewPanel,
} from "@/features/milestones/components/force-majeure-panel"
import { BreachCasePanel } from "@/features/milestones/components/breach-case-panel"
import { milestoneDetailSchema } from "@/features/milestones/api/milestones"
import {
  consentContent,
  milestoneConsent,
  sha256Hex,
} from "@/features/milestones/lib/milestone-consent"
import { vietnamTodayYmd } from "@/features/milestones/lib/presentation"
import { ArbitratorForceMajeurePage } from "@/routes/arbitrator-force-majeure-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  CONTRACT_2_ID,
  CONTRACT_ID,
  initialDetails,
} from "../src/mocks/bf04-fixtures"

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
    userId: "seller-1",
    roles: ["SELLER"],
    status: "ready",
    authenticated: true,
  })
})

afterEach(cleanup)

describe("#244 force majeure (PR #824)", () => {
  it("computes PR #824 consent hashes with CLAIM_FORCE_MAJEURE and RESOLVE_FORCE_MAJEURE prefixes", async () => {
    const milestoneId = "A1100000-0000-4000-8000-000000000008"
    const claimId = "FA000000-0000-4000-8000-000000000244"
    const idB = "F11E0000-0000-4000-8000-000000000017"
    const idA = "F11E0000-0000-4000-8000-000000000016"
    expect(
      consentContent({
        action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
        milestoneId,
        eventKnownOn: "2026-11-28",
        remainingQuantityKg: 4000,
        lateReason: "Mất điện",
        evidenceFileIds: [idB, idA],
      })
    ).toBe(
      `CLAIM_FORCE_MAJEURE|${milestoneId.toLowerCase()}|2026-11-28|4000.000|Mất điện|${idA.toLowerCase()},${idB.toLowerCase()}`
    )
    expect(
      consentContent({
        action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
        milestoneId,
        eventKnownOn: "2026-11-28",
        remainingQuantityKg: 500.5,
        lateReason: null,
        evidenceFileIds: [idA],
      })
    ).toBe(
      `CLAIM_FORCE_MAJEURE|${milestoneId.toLowerCase()}|2026-11-28|500.500||${idA.toLowerCase()}`
    )
    const claimConsent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId,
      eventKnownOn: "2026-11-28",
      remainingQuantityKg: 4000,
      lateReason: "Mất điện",
      evidenceFileIds: [idB, idA],
    })
    expect(claimConsent.presentedContentHash).toBe(
      await sha256Hex(
        `CLAIM_FORCE_MAJEURE|${milestoneId.toLowerCase()}|2026-11-28|4000.000|Mất điện|${idA.toLowerCase()},${idB.toLowerCase()}`
      )
    )

    const resolveConsent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId,
      forceMajeureClaimId: claimId,
      decision: "APPROVED",
    })
    expect(resolveConsent.presentedContentHash).toBe(
      await sha256Hex(
        `RESOLVE_FORCE_MAJEURE|${milestoneId.toLowerCase()}|${claimId.toLowerCase()}|APPROVED`
      )
    )
  })

  it("lets SELLER submit claim with optional lateReason and highlights lateReason on 400 late claim error", async () => {
    const user = userEvent.setup()
    const fileId = "f11e0000-0000-4000-8000-000000000099"
    const today = vietnamTodayYmd()
    const baseDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.milestoneIndex === 8
      )
    )
    const readyDetail = {
      ...baseDetail,
      evidence: [
        {
          fileId,
          uploadedByRole: "SELLER" as const,
          status: "READY" as const,
          uploadedAt: "2026-11-30T01:00:00Z",
        },
      ],
    }

    stub.post.mockResolvedValueOnce({ data: { fileId, status: "PROCESSING" } })
    stub.get.mockResolvedValue({ data: readyDetail })
    stub.post.mockRejectedValueOnce({
      isAxiosError: true,
      response: {
        status: 400,
        data: {
          status: 400,
          code: "VALIDATION_ERROR",
          message:
            "The report window closed on 2026-11-20; lateReason is required for a late claim",
        },
      },
    })
    stub.post.mockResolvedValueOnce({ status: 204 })

    const view = show(<ForceMajeureClaimPanel detail={readyDetail} reportWindowDays={3} />)
    expect(view.container.querySelector("#fm-late-reason")).not.toBeNull()
    fireEvent.change(view.container.querySelector("#fm-known-on")!, {
      target: { value: today },
    })
    fireEvent.change(view.container.querySelector("#fm-remaining-kg")!, {
      target: { value: "2500.5" },
    })

    const input = view.container.querySelector('input[type="file"]') as HTMLInputElement
    await user.upload(
      input,
      new File(["proof"], "xac-nhan-ubnd.jpg", { type: "image/jpeg" })
    )

    const checkbox = await screen.findByRole("checkbox")
    await waitFor(() =>
      expect(checkbox.getAttribute("data-disabled")).toBeNull()
    )
    expect(screen.getByText(/nếu bị bác, đợt giao tiếp tục theo hợp đồng/)).toBeDefined()
    await user.click(checkbox)

    await user.click(screen.getByRole("button", { name: "Báo bất khả kháng" }))
    await user.click(screen.getByRole("button", { name: "Gửi yêu cầu" }))

    const errText =
      "The report window closed on 2026-11-20; lateReason is required for a late claim"
    expect((await screen.findAllByText(errText)).length).toBeGreaterThanOrEqual(2)
    expect(
      view.container.querySelector("#fm-late-reason")?.className
    ).toContain("border-danger")

    fireEvent.change(view.container.querySelector("#fm-late-reason")!, {
      target: { value: "Mất sóng vùng sâu" },
    })
    const checkbox2 = await screen.findByRole("checkbox")
    await user.click(checkbox2)
    await user.click(screen.getByRole("button", { name: "Báo bất khả kháng" }))
    await user.click(screen.getByRole("button", { name: "Gửi yêu cầu" }))

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(3))
    const expected = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId: readyDetail.milestone.milestoneId,
      eventKnownOn: today,
      remainingQuantityKg: "2500.5",
      lateReason: "Mất sóng vùng sâu",
      evidenceFileIds: [fileId],
    })
    expect(stub.post).toHaveBeenNthCalledWith(
      3,
      expect.stringMatching(/\/force-majeure$/),
      {
        eventKnownOn: today,
        remainingQuantityKg: 2500.5,
        lateReason: "Mất sóng vùng sâu",
        evidenceFileIds: [fileId],
        consent: expected,
      },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("hides Báo bất khả kháng button when forceMajeureClaimsLeft is 0 or status is BUYER_RECEIVED/FORCE_MAJEURE_PENDING_REVIEW", async () => {
    const baseDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.milestoneIndex === 7
      )
    )
    show(<ForceMajeureClaimPanel detail={baseDetail} reportWindowDays={3} />)
    expect(screen.getByRole("button", { name: "Báo bất khả kháng" })).toBeDefined()
    cleanup()

    const exhausted = { ...baseDetail, forceMajeureClaimsLeft: 0 }
    show(<ForceMajeureClaimPanel detail={exhausted} />)
    expect(
      screen.queryByRole("button", { name: "Báo bất khả kháng" })
    ).toBeNull()
    cleanup()

    const received = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.status === "BUYER_RECEIVED"
      )
    )
    show(<ForceMajeureClaimPanel detail={received} />)
    expect(
      screen.queryByRole("button", { name: "Báo bất khả kháng" })
    ).toBeNull()
  })

  it("shows held-by-FM banner inside held BreachCasePanel, hides resolve from same Arbitrator on contested claim, and lets BUYER contest APPROVED FM", async () => {
    const overdue = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) =>
          d.contractId === CONTRACT_2_ID &&
          d.milestone.milestoneIndex === 5 &&
          d.milestone.status === "IN_PROGRESS"
      )
    )
    const detailWithOpenNonDelivery = {
      ...overdue,
      milestone: { ...overdue.milestone, status: "FORCE_MAJEURE_PENDING_REVIEW" as const },
      breachCaseId: "bc-open-nd",
      forceMajeure: {
        forceMajeureClaimId: "fa-held-1",
        contractId: overdue.contractId,
        milestoneId: overdue.milestone.milestoneId,
        milestoneIndex: 5,
        claimNumber: 1,
        eventKnownOn: "2026-11-28",
        reportDeadline: "2026-12-01",
        late: false,
        lateReason: null,
        remainingQuantityKg: 0,
        committedQuantity: overdue.milestone.committedQuantity,
        evidenceFileIds: ["f11e0000-0000-4000-8000-000000000099"],
        claimedAt: "2026-11-29T01:00:00Z",
        status: "REPORTED" as const,
        decision: null,
        resolvedAt: null,
        contestStatus: "NOT_APPLICABLE" as const,
        contestDeadline: null,
        heldBreachCaseId: "bc-open-nd",
      },
    }
    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: "bc-open-nd",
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
    show(<BreachCasePanel detail={detailWithOpenNonDelivery} role="SELLER" canAct={false} />)
    expect(
      await screen.findByText("Kết luận đang tạm giữ chờ xét bất khả kháng.")
    ).toBeDefined()
    cleanup()

    useAuthStore.setState({ userId: "arb-1", roles: ["ARBITRATOR"] })
    const fmDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_2_ID && d.milestone.milestoneIndex === 4
      )
    )
    const contestedFm = {
      ...fmDetail,
      forceMajeure: {
        ...fmDetail.forceMajeure!,
        status: "UNDER_REVIEW" as const,
        contestStatus: "CONTESTED" as const,
      },
    }
    stub.get.mockImplementation((url: string) =>
      Promise.resolve(
        url.includes("/breach-cases/")
          ? {
              data: {
                breachCaseId: contestedFm.forceMajeure!.forceMajeureClaimId,
                contractId: contestedFm.contractId,
                milestoneId: contestedFm.milestone.milestoneId,
                requestedBy: "SELLER",
                allegedBreachingRole: "BUYER",
                breachReasonCode: "FORCE_MAJEURE",
                severity: "MATERIAL",
                evidenceFileIds: contestedFm.forceMajeure!.evidenceFileIds,
                status: "UNDER_REVIEW",
                reportedAt: contestedFm.forceMajeure!.claimedAt,
                resolvedAt: null,
                resolvedBy: "arb-1",
                finalBreachingRole: null,
                decisionSource: "ARBITRATOR",
                contestStatus: "CONTESTED",
                contestDeadline: "2099-12-03T01:00:00Z",
                computedResolution: null,
              },
            }
          : { data: new Blob(["img"], { type: "image/jpeg" }) }
      )
    )
    show(<ForceMajeureReviewPanel detail={contestedFm} arbitrator />)
    expect(
      await screen.findByText("Đang chờ Arbitrator khác xét lại.")
    ).toBeDefined()
    expect(
      await screen.findByText("Hồ sơ bị phản đối phải do Arbitrator khác xét lại.")
    ).toBeDefined()
    expect(
      screen.queryByRole("button", { name: "Gửi quyết định bất khả kháng" })
    ).toBeNull()
    cleanup()

    useAuthStore.setState({ userId: "buyer-1", roles: ["BUYER"] })
    const approvedOpenWindowFm = {
      ...fmDetail,
      milestone: {
        ...fmDetail.milestone,
        status: "FORCE_MAJEURE_PENDING_REVIEW" as const,
      },
      forceMajeure: {
        ...fmDetail.forceMajeure!,
        status: "RESOLVED" as const,
        decision: "APPROVED" as const,
        remainingQuantityKg: 3500,
        resolvedAt: "2026-11-30T02:00:00Z",
        contestStatus: "OPEN" as const,
        contestDeadline: "2099-12-03T02:00:00Z",
      },
    }
    show(<ForceMajeureReviewPanel detail={approvedOpenWindowFm} arbitrator={false} />)
    expect(
      screen.getByText(/Kết luận có hiệu lực sau .* nếu không ai phản đối\./)
    ).toBeDefined()
    expect(screen.getByText(/Mức cam kết mới: 3\.500 kg/)).toBeDefined()
    cleanup()

    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: approvedOpenWindowFm.forceMajeure.forceMajeureClaimId,
        contractId: approvedOpenWindowFm.contractId,
        milestoneId: approvedOpenWindowFm.milestone.milestoneId,
        requestedBy: "SELLER",
        allegedBreachingRole: "BUYER",
        breachReasonCode: "FORCE_MAJEURE",
        severity: "MATERIAL",
        evidenceFileIds: approvedOpenWindowFm.forceMajeure.evidenceFileIds,
        status: "RESOLVED",
        reportedAt: approvedOpenWindowFm.forceMajeure.claimedAt,
        resolvedAt: "2026-11-30T02:00:00Z",
        resolvedBy: "arb-1",
        finalBreachingRole: null,
        decisionSource: "ARBITRATOR",
        contestStatus: "OPEN",
        contestDeadline: "2099-12-03T02:00:00Z",
        computedResolution: null,
      },
    })
    show(<BreachCasePanel detail={approvedOpenWindowFm} role="BUYER" canAct />)
    expect(await screen.findByRole("button", { name: "Gửi phản đối" })).toBeDefined()
    expect(screen.queryByText("Hình thức giám định khi phản đối")).toBeNull()
  })

  it("lets ARBITRATOR approve/reject pending force majeure and renders ForceMajeureClaimPage queue", async () => {
    const user = userEvent.setup()
    const fmDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_2_ID && d.milestone.milestoneIndex === 4
      )
    )

    stub.get.mockResolvedValue({ data: new Blob(["img"], { type: "image/jpeg" }) })
    useAuthStore.setState({ userId: "arb-1", roles: ["ARBITRATOR"] })
    stub.post.mockResolvedValueOnce({ status: 204 })
    show(<ForceMajeureReviewPanel detail={fmDetail} arbitrator />)
    expect(screen.getByText("Báo trễ")).toBeDefined()
    await user.click(screen.getByText(/Bác yêu cầu bất khả kháng/))
    const checkbox = await screen.findByRole("checkbox")
    await waitFor(() =>
      expect(checkbox.getAttribute("data-disabled")).toBeNull()
    )
    await user.click(checkbox)
    await user.click(
      screen.getByRole("button", { name: "Gửi quyết định bất khả kháng" })
    )
    await user.click(
      screen.getByRole("button", { name: "Xác nhận quyết định" })
    )

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    const expected = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId: fmDetail.milestone.milestoneId,
      forceMajeureClaimId: fmDetail.forceMajeure!.forceMajeureClaimId,
      decision: "REJECTED",
    })
    expect(stub.post).toHaveBeenCalledWith(
      expect.stringMatching(/\/force-majeure\/resolve$/),
      { decision: "REJECTED", consent: expected },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
    cleanup()

    stub.get.mockResolvedValueOnce({
      data: {
        content: [fmDetail.forceMajeure!],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      },
    })
    const arbView = show(<ArbitratorForceMajeurePage />)
    expect((await screen.findAllByText(/Đợt 4/)).length).toBeGreaterThan(0)
    expect(screen.getAllByText("Báo trễ").length).toBeGreaterThan(0)
    arbView.unmount()

    expect(
      contractError({
        isAxiosError: true,
        response: {
          status: 409,
          data: {
            status: 409,
            code: "FORCE_MAJEURE_CLAIM_LIMIT",
            message: "limit",
            error: "Conflict",
            timestamp: "2026-11-30T00:00:00Z",
            path: "/",
            traceId: "t",
          },
        },
      })
    ).toBe("Đợt này đã hết lượt khai bất khả kháng.")

    useAuthStore.setState({ roles: ["OPERATOR"] })
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={["/disputes/force-majeure"]}>
          <Routes>
            <Route element={<RequireRole roles={["ARBITRATOR"]} />}>
              <Route
                path="/disputes/force-majeure"
                element={<ArbitratorForceMajeurePage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    )
    expect(screen.queryByText("Yêu cầu bất khả kháng chờ xét")).toBeNull()
  })
})
