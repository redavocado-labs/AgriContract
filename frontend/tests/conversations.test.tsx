// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"
import { setupServer } from "msw/node"

import {
  getConversationAvailableActions,
  type Conversation,
} from "@/features/conversations"
import {
  conversationHandlers,
  resetConversationMockStore,
} from "@/mocks/handlers/conversations"
import { MessagesPage } from "@/routes/messages-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.mock("@/routes/layouts/app-page-shell", () => ({
  AppPageShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(...conversationHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  resetConversationMockStore()
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000001",
    roles: ["BUYER"],
    status: "ready",
  })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderAt(path: string) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route path="/workspace/messages" element={<MessagesPage />} />
            <Route
              path="/workspace/messages/:conversationId"
              element={<MessagesPage />}
            />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

const sampleConv: Conversation = {
  conversationId: "91000000-0000-4000-8000-000000000001",
  buyerOrganizationId: "00000000-0000-4000-8000-000000000101",
  sellerOrganizationId: "00000000-0000-4000-8000-000000000201",
  origin: "RFQ",
  rfqId: "71000000-0000-4000-8000-000000000001",
  rfqSummary: null,
  rfqUpdatedSinceLastRead: false,
  contractIds: [],
  status: "OPEN",
  sellerVisible: false,
  lastMessageAt: "2026-12-01T10:00:00Z",
  unread: 0,
  bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực",
}

describe("Conversation available actions (D131)", () => {
  it("allows sending in OPEN and flags first-reply notice while sellerVisible is false", () => {
    const actions = getConversationAvailableActions(sampleConv)
    expect(actions.canSendMessage).toBe(true)
    expect(actions.isReadOnly).toBe(false)
    expect(actions.waitingForBuyerFirstReply).toBe(true)
  })

  it("blocks sending in READ_ONLY", () => {
    const actions = getConversationAvailableActions({
      ...sampleConv,
      status: "READ_ONLY",
      sellerVisible: true,
    })
    expect(actions.canSendMessage).toBe(false)
    expect(actions.isReadOnly).toBe(true)
  })
})

describe("MessagesPage (MSW planned handlers)", () => {
  it("renders conversation list, binding notice, messages, and sends a new message", async () => {
    renderAt("/workspace/messages/91000000-0000-4000-8000-000000000001")
    expect(
      await screen.findByText("Chỉ điều khoản trong hợp đồng có hiệu lực")
    ).toBeTruthy()
    expect(
      await screen.findByText(/lô sàn 18 kho Ea Tu vừa đo sáng nay/)
    ).toBeTruthy()

    const input = screen.getByLabelText("Nhập tin nhắn")
    await userEvent.type(input, "Ok, bên mình sẽ gửi đề nghị ngay hôm nay.")
    await userEvent.click(screen.getByRole("button", { name: "Gửi" }))

    expect(
      await screen.findByText("Ok, bên mình sẽ gửi đề nghị ngay hôm nay.")
    ).toBeTruthy()
  })
})
