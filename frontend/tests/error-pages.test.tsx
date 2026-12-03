// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import { RequireRole } from "@/features/auth/components/auth-guards"
import { ContractFailure } from "@/features/contracts/components/contract-state"
import { NotFoundPage } from "@/routes/not-found-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ErrorState } from "@/shared/ui/error-state"

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

afterEach(() => {
  cleanup()
})

function makeAxiosError(
  status?: number,
  code?: string,
  message = "Server message"
) {
  const headers = new AxiosHeaders()
  const config = { headers }
  if (status === undefined) {
    return new AxiosError("Network Error", "ERR_NETWORK", config)
  }
  return new AxiosError(
    `HTTP ${status}`,
    "ERR_BAD_REQUEST",
    config,
    undefined,
    {
      status,
      statusText: String(status),
      headers,
      config,
      data: code ? { status, code, message } : {},
    }
  )
}

function renderWithRouter(ui: React.ReactNode, initialPath = "/") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[initialPath]}>{ui}</MemoryRouter>
    </QueryClientProvider>
  )
}

describe("ErrorState (4 kinds)", () => {
  it("renders 404 not_found with back link and no retry button", () => {
    const onRetry = vi.fn()
    renderWithRouter(
      <ErrorState
        error={makeAxiosError(404, "CONTRACT_NOT_FOUND")}
        entityName="hợp đồng"
        backHref="/contracts"
        backLabel="Về danh sách hợp đồng"
        onRetry={onRetry}
      />
    )

    expect(screen.getByText("Không tìm thấy hợp đồng")).toBeTruthy()
    const link = screen.getByRole("link", { name: "Về danh sách hợp đồng" })
    expect(link.getAttribute("href")).toBe("/contracts")
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })

  it("renders 403 forbidden with reason, back link, and no retry button", () => {
    const onRetry = vi.fn()
    renderWithRouter(
      <ErrorState
        error={makeAxiosError(403, "FORBIDDEN")}
        entityName="hợp đồng"
        forbiddenDescription="Hợp đồng chỉ hiển thị cho hai bên tham gia."
        backHref="/contracts"
        backLabel="Về danh sách hợp đồng"
        onRetry={onRetry}
      />
    )

    expect(screen.getByText("Bạn không xem được hợp đồng này")).toBeTruthy()
    expect(
      screen.getByText("Hợp đồng chỉ hiển thị cho hai bên tham gia.")
    ).toBeTruthy()
    expect(
      screen.getByRole("link", { name: "Về danh sách hợp đồng" }).getAttribute("href")
    ).toBe("/contracts")
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })

  it("renders 5xx server error with retry button", async () => {
    const user = userEvent.setup()
    const onRetry = vi.fn()
    renderWithRouter(
      <ErrorState error={makeAxiosError(503)} onRetry={onRetry} />
    )

    expect(screen.getByText("Hệ thống đang bận")).toBeTruthy()
    const retryBtn = screen.getByRole("button", { name: "Thử lại" })
    await user.click(retryBtn)
    expect(onRetry).toHaveBeenCalledTimes(1)
  })

  it("renders network error (no response) with retry button", async () => {
    const user = userEvent.setup()
    const onRetry = vi.fn()
    renderWithRouter(
      <ErrorState error={makeAxiosError(undefined)} onRetry={onRetry} />
    )

    expect(screen.getByText("Không kết nối được máy chủ")).toBeTruthy()
    expect(screen.getByText("Kiểm tra mạng rồi thử lại.")).toBeTruthy()
    const retryBtn = screen.getByRole("button", { name: "Thử lại" })
    await user.click(retryBtn)
    expect(onRetry).toHaveBeenCalledTimes(1)
  })

  it("preserves title and server message for 4xx client errors like 400 filter failure", () => {
    renderWithRouter(
      <ErrorState
        error={makeAxiosError(400, "INVALID_FILTER", "Bộ lọc ngày không hợp lệ.")}
        title="Chưa tải được danh sách"
        onRetry={vi.fn()}
      />
    )

    expect(screen.getByText("Chưa tải được danh sách")).toBeTruthy()
    expect(screen.getByText("Bộ lọc ngày không hợp lệ.")).toBeTruthy()
    expect(screen.queryByText("Hệ thống đang bận")).toBeNull()
  })
})

describe("ContractFailure", () => {
  it("shows not-found message with link to /contracts and no retry button on 404", () => {
    const retry = vi.fn()
    renderWithRouter(
      <ContractFailure
        error={makeAxiosError(404, "CONTRACT_NOT_FOUND")}
        retry={retry}
      />
    )

    expect(screen.getByText("Không tìm thấy hợp đồng")).toBeTruthy()
    expect(
      screen.getByRole("link", { name: "Về danh sách hợp đồng" }).getAttribute("href")
    ).toBe("/contracts")
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })
})

describe("RequireRole and NotFoundPage layouts", () => {
  it("renders RequireRole forbidden screen inside AppShell with sidebar and link to user's home", () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "11111111-1111-4111-8111-111111111111",
      roles: ["BUYER"],
      status: "ready",
    })

    renderWithRouter(
      <Routes>
        <Route element={<RequireRole roles={["OPERATOR"]} />}>
          <Route path="/operations" element={<p>Operations</p>} />
        </Route>
      </Routes>,
      "/operations"
    )

    expect(screen.queryByText("Operations")).toBeNull()
    expect(screen.getByText("Trang này dành cho Ban vận hành.")).toBeTruthy()
    expect(
      screen.getByRole("link", { name: "Về trang của bạn" }).getAttribute("href")
    ).toBe("/workspace")
    // Sidebar navigation is present inside AppShell
    expect(screen.getByRole("navigation")).toBeTruthy()
  })

  it("renders NotFoundPage inside AppPageShell when authenticated and PublicShell when guest", () => {
    useAuthStore.setState({
      authenticated: false,
      userId: null,
      roles: [],
      status: "ready",
    })

    renderWithRouter(<NotFoundPage />, "/abc")
    expect(screen.getByText("Không tìm thấy trang")).toBeTruthy()
    expect(
      screen.getByRole("link", { name: "Về trang chủ" }).getAttribute("href")
    ).toBe("/")
    cleanup()

    useAuthStore.setState({
      authenticated: true,
      userId: "11111111-1111-4111-8111-111111111111",
      roles: ["BUYER"],
      status: "ready",
    })

    renderWithRouter(<NotFoundPage />, "/abc")
    expect(screen.getByText("Không tìm thấy trang")).toBeTruthy()
    expect(
      screen.getByRole("link", { name: "Về trang của bạn" }).getAttribute("href")
    ).toBe("/workspace")
    expect(screen.getByRole("navigation")).toBeTruthy()
  })
})
