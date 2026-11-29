// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, type AxiosResponse } from "axios"
import { MemoryRouter } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { ReplacementPanel } from "@/features/contracts/components/replacement-panel"
import { SigningPanel } from "@/features/contracts/components/signing-panel"
import { ContractBadge } from "@/features/contracts/components/contract-state"
import type { Contract } from "@/features/contracts/types/contract"
import { useAuthStore } from "@/shared/auth/auth-store"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  toast: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
  apiClient: { get: stub.get, post: stub.post },
}))

vi.mock("@/shared/ui/toast", () => ({ useToast: () => ({ add: stub.toast }) }))

vi.mock("@/features/level2-inspection", () => ({
  useLevel2Organisations: () => ({ data: [{ name: "SGS Vietnam", active: true }], isPending: false, isError: false }),
}))

vi.mock("@/features/organization", () => ({
  useOrganizationPermissions: () => ({
    canCreateOrSign: true,
    profile: { data: { role: "BUYER", emailVerified: true } },
  }),
}))

vi.mock("@/features/auth", () => ({
  useFreshLogin: () => ({
    pendingIntent: null,
    consumeIntent: vi.fn(),
    ensureFreshLogin: vi.fn().mockResolvedValue(true),
    handleStepUpError: vi.fn().mockResolvedValue(false),
  }),
}))

const DRAFT_ID = "c0ffee05-2026-4142-8000-000000000999"

function makeContract(overrides: Partial<Contract> = {}): Contract {
  return {
    id: "c0ffee05-2026-4142-8000-000000000243",
    listingId: "1157e000-0000-4000-8000-000000000001",
    buyerId: "buyer-1",
    sellerId: "seller-1",
    status: "ACTIVE",
    generation: "coffee",
    terms: {
      agreedPrice: "95000.00",
      priceBand: { minimumUnitPrice: "85500.00", maximumUnitPrice: "104500.00" },
      toleranceRate: 0.05,
      shortfallPenaltyThreshold: 0.05,
      buyerPenaltyRate: 0.08,
      sellerPenaltyRate: 0.06,
      buyerDepositRate: 0.05,
      sellerDepositRate: 0.03,
      buyerConfirmWindowDays: 3,
      fundingLeadBusinessDays: 7,
      forceMajeureReportWindowDays: 7,
      level2InspectorOrg: "SGS Vietnam",
    },
    hash: "a".repeat(64),
    milestones: [
      {
        milestoneId: "m-1",
        milestoneIndex: 1,
        status: "IN_PROGRESS",
        fundingStatus: "LOCKED",
        fundingScheduledDate: "2026-11-20",
        committedQuantity: 5000,
        batchAmount: "475000000.00",
        effectiveUnitPrice: "95000.00",
        acceptedPriceAdjustment: null,
        expectedDeliveryDate: "2027-01-15",
        graceDays: 2,
        fundingDelayBusinessDays: 0,
        effectiveDeliveryDeadline: "2027-01-17",
      },
    ],
    replacementProposalsUsed: { BUYER: 0, SELLER: 0 },
    ...overrides,
  }
}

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
  useAuthStore.setState({
    userId: "buyer-1",
    roles: ["BUYER"],
    status: "ready",
    authenticated: true,
  })
})

afterEach(cleanup)

function conflictError(message: string) {
  const response = {
    status: 409,
    statusText: "Conflict",
    headers: {},
    config: {} as AxiosResponse["config"],
    data: {
      status: 409,
      code: "MILESTONE_DELIVERY_IN_PROGRESS",
      message,
    },
  } as AxiosResponse
  return new AxiosError("Conflict", "ERR_BAD_REQUEST", response.config, undefined, response)
}

describe("#243 contract replacement", () => {
  it("prefills terms from active contract and submits replacement proposal", async () => {
    const user = userEvent.setup()
    stub.post.mockResolvedValue({
      status: 201,
      data: {
        contractId: DRAFT_ID,
        listingId: "1157e000-0000-4000-8000-000000000001",
        buyerId: "buyer-1",
        sellerId: "seller-1",
        status: "OFFERED",
        terms: { agreedPrice: "98000.00" },
        signedContentHash: "b".repeat(64),
        replacesContractId: "c0ffee05-2026-4142-8000-000000000243",
        milestones: [],
      },
    })

    show(<ReplacementPanel contract={makeContract()} />)
    await user.click(
      screen.getByRole("button", { name: "Đề xuất thay thế hợp đồng" })
    )

    const priceInput = screen.getByLabelText(/Đơn giá thoả thuận/i) as HTMLInputElement
    expect(priceInput.value).toBe("95000.00")
    await user.clear(priceInput)
    await user.type(priceInput, "98000.00")

    await user.click(screen.getByRole("button", { name: "Gửi đề xuất thay thế" }))

    await waitFor(() => expect(stub.post).toHaveBeenCalledTimes(1))
    expect(stub.post.mock.calls[0]?.[0]).toBe(
      "/api/v1/contracts/c0ffee05-2026-4142-8000-000000000243/replacement/propose"
    )
    const sent = stub.post.mock.calls[0]?.[1] as {
      listingId: string
      terms: { agreedPrice: string }
    }
    expect(sent.listingId).toBe("1157e000-0000-4000-8000-000000000001")
    expect(sent.terms.agreedPrice).toBe("98000.00")
    expect(stub.toast).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Đã gửi đề xuất thay thế hợp đồng" })
    )
  })

  it("hides propose button when limit is 3 or open proposal/termination exists, and shows banner + confirm for counterparty", async () => {
    const user = userEvent.setup()
    show(
      <ReplacementPanel
        contract={makeContract({
          replacementProposalsUsed: { BUYER: 3, SELLER: 0 },
        })}
      />
    )
    expect(
      screen.queryByRole("button", { name: "Đề xuất thay thế hợp đồng" })
    ).toBeNull()
    cleanup()

    show(
      <ReplacementPanel
        contract={makeContract({
          mutualTerminationProposal: {
            proposedBy: "SELLER",
            proposedAt: new Date().toISOString(),
            expiresAt: new Date(Date.now() + 86_400_000).toISOString(),
          },
        })}
      />
    )
    expect(
      screen.queryByRole("button", { name: "Đề xuất thay thế hợp đồng" })
    ).toBeNull()
    cleanup()

    stub.post.mockRejectedValueOnce(
      conflictError("Đợt 1 đang giao, không thể thay thế hợp đồng.")
    )

    show(
      <ReplacementPanel
        contract={makeContract({
          replacementProposal: {
            replacementContractId: DRAFT_ID,
            proposedBy: "SELLER",
            proposedAt: new Date().toISOString(),
            expiresAt: new Date(Date.now() + 86_400_000).toISOString(),
            confirmedAt: null,
          },
        })}
      />
    )

    expect(
      screen.queryByRole("button", { name: "Đề xuất thay thế hợp đồng" })
    ).toBeNull()
    const link = screen.getByRole("link", {
      name: new RegExp(`#${DRAFT_ID.slice(0, 8)}`),
    })
    expect(link.getAttribute("href")).toBe(`/contracts/${DRAFT_ID}`)

    await user.click(screen.getByRole("button", { name: "Đồng ý thay thế" }))
    await waitFor(() =>
      expect(
        screen.getByText("Đợt 1 đang giao, không thể thay thế hợp đồng.")
      ).toBeDefined()
    )
  })

  it("blocks signing on unconfirmed replacement draft and displays server 409 message", async () => {
    const user = userEvent.setup()
    const draft = makeContract({
      id: DRAFT_ID,
      status: "OFFERED",
      replacesContractId: "c0ffee05-2026-4142-8000-000000000243",
    })
    show(<SigningPanel contract={draft} replacementConfirmed={false} />)
    expect(
      screen.getByText(/chưa thể ký vì bên còn lại chưa bấm “Đồng ý thay thế”/i)
    ).toBeDefined()
    expect(
      (screen.getByRole("button", { name: "Gửi mã OTP" }) as HTMLButtonElement)
        .disabled
    ).toBe(true)
    cleanup()

    stub.post.mockRejectedValueOnce(
      conflictError("Đợt 1 đang giao, không thể thay thế hợp đồng.")
    )
    show(<SigningPanel contract={draft} replacementConfirmed />)
    await user.click(screen.getByRole("checkbox"))
    await user.click(screen.getByRole("button", { name: "Gửi mã OTP" }))
    await waitFor(() =>
      expect(
        screen.getByText("Đợt 1 đang giao, không thể thay thế hợp đồng.")
      ).toBeDefined()
    )
  })

  it("renders status labels for REPLACEMENT_PENDING, SUPERSEDE_REFUND_PENDING, SUPERSEDED", () => {
    show(
      <>
        <ContractBadge status="REPLACEMENT_PENDING" />
        <ContractBadge status="SUPERSEDE_REFUND_PENDING" />
        <ContractBadge status="SUPERSEDED" />
      </>
    )
    expect(screen.getByText("Đang thay thế")).toBeDefined()
    expect(screen.getByText("Đang hoàn tiền để thay thế")).toBeDefined()
    expect(screen.getByText("Đã được thay thế")).toBeDefined()
  })
})
