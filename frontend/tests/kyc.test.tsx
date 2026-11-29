// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { OperatorKycPage } from "@/routes/operator-kyc-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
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

function show(path = "/operations/kyc") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route path="/operations/kyc" element={<OperatorKycPage />} />
            </Route>
            <Route path="*" element={<p>other page</p>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

beforeEach(() => {
  stub.get.mockReset()
  stub.post.mockReset()
  useAuthStore.setState({
    authenticated: true,
    userId: "op-1",
    roles: ["OPERATOR"],
    status: "ready",
  })
})
afterEach(cleanup)

describe("Operator KYC workbench (BF-01)", () => {
  it("blocks ADMIN without OPERATOR fallback", () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "admin-1",
      roles: ["ADMIN"],
      status: "ready",
    })
    show()
    expect(
      screen.getByText(/chưa có vai trò phù hợp/i)
    ).toBeTruthy()
    expect(stub.get).not.toHaveBeenCalled()
  })

  it("loads queue, opens profile, and approves with explicit null expiry", async () => {
    const user = userEvent.setup()
    stub.get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/admin/users") {
        return {
          data: {
            content: [
              {
                userId: "u-pending-1",
                organizationName: "HTX Cà phê Cư M'gar",
                role: "SELLER",
                verificationStatus: "PENDING",
              },
            ],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
          },
        }
      }
      if (url === "/api/v1/admin/users/u-pending-1") {
        return {
          data: {
            userId: "u-pending-1",
            organizationName: "HTX Cà phê Cư M'gar",
            role: "SELLER",
            email: "cumgar@example.test",
            phone: "0912345678",
            verificationStatus: "PENDING",
            authorizationExpiresAt: null,
            verifiedByActorId: null,
            verifiedAt: null,
            rejectionReason: null,
          },
        }
      }
      throw new Error(`Unexpected GET ${url}`)
    })
    stub.post.mockResolvedValue({
      data: {
        userId: "u-pending-1",
        verificationStatus: "VERIFIED",
        authorizationExpiresAt: null,
        verifiedByActorId: "op-1",
        verifiedAt: "2026-11-29T12:00:00Z",
        rejectionReason: null,
      },
    })

    show()

    expect(await screen.findByText("cumgar@example.test")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Duyệt hồ sơ" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/users/u-pending-1/verify",
        { authorizationExpiresAt: null }
      )
    })
  })

  it("rejects profile with non-blank reason", async () => {
    const user = userEvent.setup()
    stub.get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/admin/users") {
        return {
          data: {
            content: [
              {
                userId: "u-pending-2",
                organizationName: "Công ty Cao Nguyên",
                role: "BUYER",
                verificationStatus: "PENDING",
              },
            ],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
          },
        }
      }
      return {
        data: {
          userId: "u-pending-2",
          organizationName: "Công ty Cao Nguyên",
          role: "BUYER",
          email: "caonguyen@example.test",
          phone: null,
          verificationStatus: "PENDING",
          authorizationExpiresAt: null,
          verifiedByActorId: null,
          verifiedAt: null,
          rejectionReason: null,
        },
      }
    })
    stub.post.mockResolvedValue({
      data: {
        userId: "u-pending-2",
        verificationStatus: "REJECTED",
        authorizationExpiresAt: null,
        verifiedByActorId: "op-1",
        verifiedAt: "2026-11-29T12:05:00Z",
        rejectionReason: "Thiếu dấu mộc pháp nhân",
      },
    })

    show()

    expect(await screen.findByText("caonguyen@example.test")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Từ chối hồ sơ" }))
    await user.type(
      screen.getByLabelText(/Lý do từ chối/),
      "Thiếu dấu mộc pháp nhân"
    )
    await user.click(
      screen.getByRole("button", { name: "Xác nhận từ chối" })
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/users/u-pending-2/reject",
        { reason: "Thiếu dấu mộc pháp nhân" }
      )
    })
  })
})
