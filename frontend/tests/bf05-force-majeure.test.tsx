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

describe("#244 force majeure D127 (PR #819)", () => {
  it("computes D127 consent hashes with sorted evidenceFileIds and lateReason", async () => {
    const milestoneId = "A1100000-0000-4000-8000-000000000008"
    const idB = "F11E0000-0000-4000-8000-000000000017"
    const idA = "F11E0000-0000-4000-8000-000000000016"
    expect(
      consentContent({
        action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
        milestoneId,
        eventKnownOn: "2026-11-28",
        remainingQuantityKg: 4000,
        evidenceFileIds: [idB, idA],
        lateReason: "Mất điện",
      })
    ).toBe(
      `CLAIM_FORCE_MAJEURE_AS_SELLER|${milestoneId.toLowerCase()}|2026-11-28|4000.000|${idA.toLowerCase()},${idB.toLowerCase()}|Mất điện`
    )
    const claimConsent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId,
      eventKnownOn: "2026-11-28",
      remainingQuantityKg: 4000,
      evidenceFileIds: [idB, idA],
      lateReason: "Mất điện",
    })
    expect(claimConsent.presentedContentHash).toBe(
      await sha256Hex(
        `CLAIM_FORCE_MAJEURE_AS_SELLER|${milestoneId.toLowerCase()}|2026-11-28|4000.000|${idA.toLowerCase()},${idB.toLowerCase()}|Mất điện`
      )
    )

    const resolveConsent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId,
      decision: "APPROVED",
    })
    expect(resolveConsent.presentedContentHash).toBe(
      await sha256Hex(
        `RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR|${milestoneId.toLowerCase()}|APPROVED`
      )
    )
  })

  it("lets SELLER submit D127 claim with eventKnownOn, remainingQuantityKg, lateReason: null when on time, and evidenceFileIds[]", async () => {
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
    stub.post.mockResolvedValueOnce({ status: 204 })

    const view = show(<ForceMajeureClaimPanel detail={readyDetail} reportWindowDays={3} />)
    fireEvent.change(view.container.querySelector("#fm-known-on")!, {
      target: { value: today },
    })
    fireEvent.change(view.container.querySelector("#fm-remaining-kg")!, {
      target: { value: "2500" },
    })
    expect(view.container.querySelector("#fm-late-reason")).toBeNull()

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

    await user.click(
      screen.getByRole("button", { name: "Khai bất khả kháng cho đợt này" })
    )
    await user.click(screen.getByRole("button", { name: "Gửi yêu cầu" }))

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(2))
    const expected = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId: readyDetail.milestone.milestoneId,
      eventKnownOn: today,
      remainingQuantityKg: 2500,
      evidenceFileIds: [fileId],
      lateReason: "",
    })
    expect(stub.post).toHaveBeenNthCalledWith(
      2,
      expect.stringMatching(/\/force-majeure$/),
      {
        eventKnownOn: today,
        remainingQuantityKg: 2500,
        lateReason: null,
        evidenceFileIds: [fileId],
        consent: expected,
      },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("requires lateReason when past report window and hides claim when forceMajeureClaimsLeft is 0 or BUYER_RECEIVED", async () => {
    const baseDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.milestoneIndex === 7
      )
    )
    const { container, unmount } = show(
      <ForceMajeureClaimPanel detail={baseDetail} reportWindowDays={1} />
    )
    fireEvent.change(container.querySelector("#fm-known-on")!, {
      target: { value: "2020-01-01" },
    })
    expect(container.querySelector("#fm-late-reason")).not.toBeNull()
    expect(screen.getByText(/bắt buộc nêu lý do báo trễ/)).toBeDefined()
    unmount()

    const exhausted = { ...baseDetail, forceMajeureClaimsLeft: 0 }
    show(<ForceMajeureClaimPanel detail={exhausted} />)
    expect(
      screen.queryByRole("button", { name: "Khai bất khả kháng cho đợt này" })
    ).toBeNull()
    cleanup()

    const received = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_ID && d.milestone.status === "BUYER_RECEIVED"
      )
    )
    show(<ForceMajeureClaimPanel detail={received} />)
    expect(
      screen.queryByRole("button", { name: "Khai bất khả kháng cho đợt này" })
    ).toBeNull()
  })

  it("allows SELLER FM claim during pending NON_DELIVERY breach, hides resolve from same Arbitrator on contested claim, and lets BUYER contest APPROVED FM", async () => {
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
      breachCaseId: "bc-open-nd",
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
    show(<ForceMajeureClaimPanel detail={detailWithOpenNonDelivery} />)
    expect(
      await screen.findByRole("button", { name: "Khai bất khả kháng cho đợt này" })
    ).toBeDefined()
    cleanup()

    // Same Arbitrator check when status UNDER_REVIEW + CONTESTED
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
      await screen.findByText("Hồ sơ bị phản đối phải do Arbitrator khác xét lại.")
    ).toBeDefined()
    expect(
      screen.queryByRole("button", { name: "Gửi quyết định bất khả kháng" })
    ).toBeNull()
    cleanup()

    // Buyer sees contest form on APPROVED FM without Level 1.5/2 selector
    useAuthStore.setState({ userId: "buyer-1", roles: ["BUYER"] })
    const approvedFm = {
      ...fmDetail,
      milestone: { ...fmDetail.milestone, status: "SETTLED" as const },
      forceMajeure: {
        ...fmDetail.forceMajeure!,
        status: "RESOLVED" as const,
        decision: "APPROVED" as const,
        remainingQuantityKg: 0,
        resolvedAt: "2026-11-30T02:00:00Z",
        contestStatus: "OPEN" as const,
        contestDeadline: "2099-12-03T02:00:00Z",
      },
    }
    stub.get.mockResolvedValueOnce({
      data: {
        breachCaseId: approvedFm.forceMajeure.forceMajeureClaimId,
        contractId: approvedFm.contractId,
        milestoneId: approvedFm.milestone.milestoneId,
        requestedBy: "SELLER",
        allegedBreachingRole: "BUYER",
        breachReasonCode: "FORCE_MAJEURE",
        severity: "MATERIAL",
        evidenceFileIds: approvedFm.forceMajeure.evidenceFileIds,
        status: "RESOLVED",
        reportedAt: approvedFm.forceMajeure.claimedAt,
        resolvedAt: "2026-11-30T02:00:00Z",
        resolvedBy: "arb-1",
        finalBreachingRole: null,
        decisionSource: "ARBITRATOR",
        contestStatus: "OPEN",
        contestDeadline: "2099-12-03T02:00:00Z",
        computedResolution: null,
      },
    })
    show(<BreachCasePanel detail={approvedFm} role="BUYER" canAct />)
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
