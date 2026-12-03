// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import {
  NotificationListPanel,
  NotificationPreferencesCard,
} from "@/features/notifications"
import {
  notificationHandlers,
  resetNotificationMocks,
} from "@/mocks/handlers/notifications"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "planned")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(...notificationHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "planned")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  vi.stubEnv("VITE_MOCK_API", "planned")
  resetNotificationMocks()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderWithProviders(ui: React.ReactNode) {
  useAuthStore.setState({
    authenticated: true,
    userId: "11111111-1111-4111-8111-111111111111",
    roles: ["BUYER"],
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <MemoryRouter>
      <ToastProvider>
        <QueryClientProvider client={client}>{ui}</QueryClientProvider>
      </ToastProvider>
    </MemoryRouter>
  )
}

describe("In-app Notifications & Email Preferences (MSW planned handlers)", () => {
  it("lists notifications, filters unread, and marks all read", async () => {
    const user = userEvent.setup()
    renderWithProviders(<NotificationListPanel />)

    expect(await screen.findByText("2 chưa đọc")).toBeTruthy()
    expect(screen.getByText("Tiền đợt giao hàng đã được khoá")).toBeTruthy()

    await user.click(screen.getByRole("tab", { name: "Chưa đọc" }))
    expect(
      await screen.findByText("Điều khoản hợp đồng đã được cập nhật")
    ).toBeTruthy()
    expect(screen.queryByText("Hồ sơ tổ chức đã được xác minh")).toBeNull()

    await user.click(screen.getByRole("button", { name: "Đánh dấu đọc hết" }))
    expect(await screen.findByText("Đã đọc hết")).toBeTruthy()
    expect(
      await screen.findByText("Không có thông báo chưa đọc")
    ).toBeTruthy()
  })

  it("loads and updates email notification preferences", async () => {
    const user = userEvent.setup()
    renderWithProviders(<NotificationPreferencesCard />)

    const deliveryCheckbox = await screen.findByRole("checkbox", {
      name: /Giao hàng từng đợt/i,
    })
    expect((deliveryCheckbox as HTMLInputElement).getAttribute("aria-checked")).toBe(
      "true"
    )

    await user.click(deliveryCheckbox)

    expect(
      await screen.findByText("Đã tắt email nhóm Giao hàng từng đợt")
    ).toBeTruthy()
    expect(
      screen.getByText(/Mã OTP xác thực và các thông báo pháp lý bắt buộc/i)
    ).toBeTruthy()
  })

  it("gates inbox queries and shows unavailable banner when planned mock is off", () => {
    vi.stubEnv("VITE_MOCK_API", "")
    renderWithProviders(<NotificationListPanel />)

    expect(
      screen.getByText(/Hộp thông báo trong ứng dụng chưa được máy chủ hỗ trợ/i)
    ).toBeTruthy()
  })
})
