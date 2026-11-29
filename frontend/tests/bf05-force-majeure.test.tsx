// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  ForceMajeureClaimPanel,
  ForceMajeureReviewPanel,
} from "@/features/milestones/components/force-majeure-panel"
import { milestoneDetailSchema } from "@/features/milestones/api/milestones"
import {
  consentContent,
  milestoneConsent,
  sha256Hex,
} from "@/features/milestones/lib/milestone-consent"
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

describe("#244 force majeure temporary consent, claim, and arbitrator review", () => {
  it("computes temporary FM consent hashes per §3.2.3 pattern", async () => {
    const milestoneId = "A1100000-0000-4000-8000-000000000008"
    const evidenceFileId = "F11E0000-0000-4000-8000-000000000016"
    expect(
      consentContent({ action: "CLAIM_FORCE_MAJEURE", milestoneId, evidenceFileId })
    ).toBe(
      `CLAIM_FORCE_MAJEURE|${milestoneId.toLowerCase()}|${evidenceFileId.toLowerCase()}`
    )
    const claimConsent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE",
      milestoneId,
      evidenceFileId,
    })
    expect(claimConsent.presentedContentHash).toBe(
      await sha256Hex(
        `CLAIM_FORCE_MAJEURE|${milestoneId.toLowerCase()}|${evidenceFileId.toLowerCase()}`
      )
    )

    const resolveConsent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE",
      milestoneId,
      decision: "APPROVED",
    })
    expect(resolveConsent.presentedContentHash).toBe(
      await sha256Hex(
        `RESOLVE_FORCE_MAJEURE|${milestoneId.toLowerCase()}|APPROVED`
      )
    )
  })

  it("lets SELLER upload evidence and claim force majeure on a CREATED milestone", async () => {
    const user = userEvent.setup()
    const fileId = "f11e0000-0000-4000-8000-000000000099"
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

    const view = show(<ForceMajeureClaimPanel detail={readyDetail} />)
    const input = view.container.querySelector('input[type="file"]') as HTMLInputElement
    await user.upload(
      input,
      new File(["proof"], "bao-lu.jpg", { type: "image/jpeg" })
    )

    const checkbox = await screen.findByRole("checkbox")
    await waitFor(() =>
      expect(checkbox.getAttribute("data-disabled")).toBeNull()
    )
    await user.click(checkbox)

    await user.click(
      screen.getByRole("button", { name: "Khai bất khả kháng cho đợt này" })
    )
    expect(screen.getByText(/Điều 156 & 351 BLDS 2015/)).toBeDefined()
    await user.click(screen.getByRole("button", { name: "Gửi yêu cầu" }))

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(2))
    const expected = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE",
      milestoneId: readyDetail.milestone.milestoneId,
      evidenceFileId: fileId,
    })
    expect(stub.post).toHaveBeenNthCalledWith(
      2,
      expect.stringMatching(/\/force-majeure$/),
      { evidenceFileId: fileId, consent: expected },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("lets ARBITRATOR approve/reject pending force majeure and hides controls from non-ARBITRATOR", async () => {
    const user = userEvent.setup()
    const fmDetail = milestoneDetailSchema.parse(
      initialDetails().find(
        (d) => d.contractId === CONTRACT_2_ID && d.milestone.milestoneIndex === 4
      )
    )

    stub.get.mockResolvedValue({ data: new Blob(["img"], { type: "image/jpeg" }) })

    const sellerView = show(
      <ForceMajeureReviewPanel detail={fmDetail} arbitrator={false} />
    )
    expect(screen.getByText("Chờ trọng tài xét")).toBeDefined()
    expect(
      screen.queryByRole("button", { name: "Gửi quyết định bất khả kháng" })
    ).toBeNull()
    sellerView.unmount()

    useAuthStore.setState({ userId: "arb-1", roles: ["ARBITRATOR"] })
    stub.post.mockResolvedValueOnce({ status: 204 })
    show(<ForceMajeureReviewPanel detail={fmDetail} arbitrator />)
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
      action: "RESOLVE_FORCE_MAJEURE",
      milestoneId: fmDetail.milestone.milestoneId,
      decision: "REJECTED",
    })
    expect(stub.post).toHaveBeenCalledWith(
      expect.stringMatching(/\/force-majeure\/resolve$/),
      { decision: "REJECTED", consent: expected },
      { headers: { "Idempotency-Key": expect.any(String) } }
    )
  })

  it("renders ARBITRATOR force majeure queue and enforces ARBITRATOR role guard", async () => {
    useAuthStore.setState({ userId: "arb-1", roles: ["ARBITRATOR"] })
    stub.get.mockResolvedValueOnce({
      data: {
        content: [
          {
            forceMajeureClaimId: "fa000000-0000-4000-8000-000000000244",
            contractId: CONTRACT_2_ID,
            milestoneId: "a1100000-0000-4000-8000-000000000004",
            milestoneIndex: 4,
            milestoneStatus: "FORCE_MAJEURE_PENDING_REVIEW",
            fundingStatus: "NOT_REQUESTED",
            evidenceFileId: "f11e0000-0000-4000-8000-000000000016",
            claimedAt: "2026-11-30T01:00:00Z",
            expectedDeliveryDate: "2026-12-10",
          },
        ],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      },
    })

    const arbView = show(<ArbitratorForceMajeurePage />)
    expect((await screen.findAllByText(/Đợt 4/)).length).toBeGreaterThan(0)
    const link = screen.getAllByRole("link", {
      name: /Xem bằng chứng/,
    })[0] as HTMLAnchorElement
    expect(link.getAttribute("href")).toBe(
      `/contracts/${CONTRACT_2_ID}/milestones/a1100000-0000-4000-8000-000000000004`
    )
    arbView.unmount()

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
