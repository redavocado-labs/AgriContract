// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

import { IntakeFailuresTab } from "@/features/level2-inspection/components/intake-failures-tab"

const URL = "http://localhost:8080/api/v1/admin/files/email-intake-failures"
const server = setupServer()

beforeAll(() => server.listen({ onUnhandledRequest: "error" }))
afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})
afterEach(() => {
  cleanup()
  server.resetHandlers()
})

const row = (n: number, extra: object = {}) => ({
  id: `aaaaaaaa-0000-4000-8000-${String(n).padStart(12, "0")}`,
  receivedAt: "2026-12-29T02:00:00Z",
  reason: `reason ${n}`,
  senderDomain: null,
  subject: null,
  attachmentName: null,
  ...extra,
})

const answer = (content: object[], page = 0, totalElements = content.length) =>
  HttpResponse.json({ content, page, size: 20, totalElements })

function renderTab() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <IntakeFailuresTab />
    </QueryClientProvider>
  )
}

describe("Level 2 mails that failed intake", () => {
  it("shows what is known and leaves out null fields", async () => {
    server.use(
      http.get(URL, () =>
        answer([
          row(1, {
            reason: 'virus detected (from vinacontrol.com.vn, subject "Report 123")',
          }),
          row(2, {
            senderDomain: "sgs.example.com",
            subject: "Report 456",
            attachmentName: "report.docx",
          }),
        ])
      )
    )
    renderTab()

    const [bare, full] = await screen.findAllByRole("listitem")
    expect(bare!.textContent).toBe(
      'virus detected (from vinacontrol.com.vn, subject "Report 123")Nhận lúc 09:00 29/12/26'
    )
    expect(within(full!).getByRole("heading").textContent).toBe("Report 456")
    expect(full!.textContent).toContain("Tệp: report.docx")
    expect(full!.textContent).toContain("Từ sgs.example.com")
    expect(screen.getByText(/Tải lên thủ công/)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Trang sau" })).toBeNull()
  })

  it("explains an empty list", async () => {
    server.use(http.get(URL, () => answer([])))
    renderTab()
    expect(await screen.findByText("Không có mail lỗi")).toBeTruthy()
  })

  it("offers a retry after an error", async () => {
    server.use(
      http.get(URL, () => new HttpResponse(null, { status: 503 }), { once: true }),
      http.get(URL, () => answer([row(1)]))
    )
    renderTab()
    await userEvent.click(await screen.findByRole("button", { name: "Thử lại" }))
    expect(await screen.findByText("reason 1")).toBeTruthy()
  })

  it("asks the server for the next page", async () => {
    const asked: string[] = []
    server.use(
      http.get(URL, ({ request }) => {
        const params = new globalThis.URL(request.url).searchParams
        asked.push(params.toString())
        const page = Number(params.get("page"))
        return answer([row(page + 1)], page, 21)
      })
    )
    renderTab()
    expect(await screen.findByText("Trang 1 / 2")).toBeTruthy()

    await userEvent.click(screen.getByRole("button", { name: "Trang sau" }))

    expect(await screen.findByText("reason 2")).toBeTruthy()
    expect(asked).toEqual(["page=0&size=20", "page=1&size=20"])
    expect(
      screen.getByRole<HTMLButtonElement>("button", { name: "Trang sau" }).disabled
    ).toBe(true)
  })
})
