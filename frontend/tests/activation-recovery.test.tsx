// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { ActivationRecoveryPanel } from "@/features/contracts/components/activation-recovery-panel"
import type { Contract } from "@/features/contracts/types/contract"
import { RemedyRetryPage } from "@/routes/remedy-retry-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({
  post: vi.fn(),
  delete: vi.fn(),
  ensureFreshLogin: vi.fn(),
  handleStepUpError: vi.fn(),
  consumeIntent: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "33333333-3333-4333-8333-333333333333",
  apiClient: { post: stub.post, delete: stub.delete },
}))
vi.mock("@/features/auth", () => ({
  useFreshLogin: () => ({
    ensureFreshLogin: stub.ensureFreshLogin,
    handleStepUpError: stub.handleStepUpError,
    consumeIntent: stub.consumeIntent,
    pendingIntent: null,
  }),
}))
vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => (
    <>{children}</>
  ),
}))

const signedContractWithFailedDeposit: Contract = {
  id: "44444444-4444-4444-8444-444444444444",
  listingId: "71000000-0000-4000-8000-000000000001",
  buyerId: "buyer-1",
  sellerId: "seller-1",
  status: "SIGNED",
  generation: "coffee",
  terms: {},
  hash: "a".repeat(64),
  milestones: [],
  activationRecovery: {
    depositLockFailedAt: "2026-11-29T01:00:00Z",
    oneSidedCancelAllowedFrom: "2026-12-01T01:00:00Z",
    cancelRequestedBy: [],
  },
}

function renderPanel(contract: Contract) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <ActivationRecoveryPanel contract={contract} />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

beforeEach(() => {
  stub.post.mockReset()
  stub.delete.mockReset()
  stub.ensureFreshLogin.mockReset().mockResolvedValue(true)
  stub.handleStepUpError.mockReset().mockResolvedValue(false)
  stub.consumeIntent.mockReset()
})
afterEach(cleanup)

describe("Activation recovery (BF-03 steps 15–16)", () => {
  it("initiates and verifies buyer cancel request with consent + OTP", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
    })
    stub.post.mockImplementation(async (url: string) => {
      if (url.endsWith("/cancel/initiate")) {
        return {
          status: 200,
          data: {
            otpId: "otp-cancel-1",
            expiresAt: new Date(Date.now() + 60_000).toISOString(),
          },
        }
      }
      return { status: 204 }
    })

    renderPanel(signedContractWithFailedDeposit)

    await user.click(
      screen.getByRole("checkbox", {
        name: /Tôi đã đọc và đồng ý yêu cầu huỷ hợp đồng/,
      })
    )
    await user.click(
      screen.getByRole("button", { name: "Xin huỷ hợp đồng (nhận OTP)" })
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/contracts/44444444-4444-4444-8444-444444444444/activation/cancel/initiate",
        {
          requesterRole: "BUYER",
          consentStatementVersion: "1.0",
          presentedContentHash: "a".repeat(64),
        },
        expect.any(Object)
      )
    })

    const otpInputs = screen.getAllByRole("textbox")
    for (let i = 0; i < 6; i++) {
      await user.type(otpInputs[i]!, String(i + 1))
    }
    await user.click(
      screen.getByRole("button", { name: "Xác nhận huỷ bằng OTP" })
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/contracts/44444444-4444-4444-8444-444444444444/activation/cancel/verify",
        { otpId: "otp-cancel-1", otpCode: "123456" },
        expect.any(Object)
      )
    })
  })

  it("allows withdrawing standing cancel request", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
    })
    stub.delete.mockResolvedValue({ status: 204 })

    renderPanel({
      ...signedContractWithFailedDeposit,
      activationRecovery: {
        ...signedContractWithFailedDeposit.activationRecovery!,
        cancelRequestedBy: ["BUYER"],
      },
    })

    await user.click(screen.getByRole("button", { name: "Rút yêu cầu huỷ" }))

    await waitFor(() => {
      expect(stub.delete).toHaveBeenCalledWith(
        "/api/v1/contracts/44444444-4444-4444-8444-444444444444/activation/cancel",
        expect.any(Object)
      )
    })
  })

  it("submits operator deposit lock retry on RemedyRetryPage", async () => {
    const user = userEvent.setup()
    stub.post.mockResolvedValue({ status: 204 })
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter
          initialEntries={[
            "/operations/remedy?contractId=44444444-4444-4444-8444-444444444444",
          ]}
        >
          <RemedyRetryPage />
        </MemoryRouter>
      </QueryClientProvider>
    )

    await user.click(
      screen.getByRole("button", { name: "Thử lại khoá tiền cọc" })
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/contracts/44444444-4444-4444-8444-444444444444/activation/retry-deposit-lock",
        undefined,
        expect.any(Object)
      )
    })
  })
})
