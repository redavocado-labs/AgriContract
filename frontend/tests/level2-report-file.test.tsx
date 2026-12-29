// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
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

import type { Level2PendingReport } from "@/features/level2-inspection/api/level2-intake"
import { PendingReportDetail } from "@/features/level2-inspection/components/pending-report-detail"
import { ToastProvider } from "@/shared/ui/toast"

const REPORT_ID = "aaaaaaaa-0000-4000-8000-000000000001"
const BASE = `http://localhost:8080/api/v1/admin/inspections/level2/reports/${REPORT_ID}`

const report: Level2PendingReport = {
  reportId: REPORT_ID,
  fileId: "bbbbbbbb-0000-4000-8000-000000000001",
  reportFileHash: "a".repeat(64),
  receivedAt: "2026-12-29T02:00:00Z",
  senderDomain: "vinacontrol.com.vn",
  spfDkimResult: "PASS",
  subject: "Report 123",
  commissionId: "cccccccc-0000-4000-8000-000000000001",
  contractId: "dddddddd-0000-4000-8000-000000000001",
  milestoneId: "eeeeeeee-0000-4000-8000-000000000001",
}

const server = setupServer()
const openWindow = vi.fn()

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" })
  vi.stubGlobal("open", openWindow)
  URL.createObjectURL = vi.fn(() => "blob:report")
  URL.revokeObjectURL = vi.fn()
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
  vi.unstubAllGlobals()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  openWindow.mockClear()
})

function renderDetail() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ToastProvider>
        <PendingReportDetail
          report={report}
          allCommissions={[]}
          selectableCommissions={[]}
        />
      </ToastProvider>
    </QueryClientProvider>
  )
}

const button = (name: string) =>
  screen.getByRole<HTMLButtonElement>("button", { name })

const pdf = () =>
  new HttpResponse("%PDF-1.7", { headers: { "Content-Type": "application/pdf" } })

describe("Level 2 report file", () => {
  it("unlocks approve and reject only after the file was opened", async () => {
    server.use(http.get(`${BASE}/file`, pdf))
    renderDetail()
    expect(button("Duyệt báo cáo").disabled).toBe(true)
    expect(button("Từ chối báo cáo").disabled).toBe(true)

    await userEvent.click(button("Mở tệp báo cáo"))

    await waitFor(() => expect(button("Duyệt báo cáo").disabled).toBe(false))
    expect(button("Từ chối báo cáo").disabled).toBe(false)
    expect(openWindow).toHaveBeenCalledWith("blob:report", "_blank", "noopener")
    expect(button("Mở lại tệp báo cáo").disabled).toBe(false)
  })

  it("stays locked when the file cannot be read, and can be retried", async () => {
    server.use(http.get(`${BASE}/file`, () => new HttpResponse(null, { status: 503 })))
    renderDetail()

    await userEvent.click(button("Mở tệp báo cáo"))

    expect((await screen.findByRole("alert")).textContent).toContain(
      "Dịch vụ lưu trữ tệp tạm thời không khả dụng"
    )
    expect(openWindow).not.toHaveBeenCalled()
    expect(button("Duyệt báo cáo").disabled).toBe(true)
    expect(button("Từ chối báo cáo").disabled).toBe(true)
    expect(button("Mở tệp báo cáo").disabled).toBe(false)
  })

  it("says what to do when the backend answers REPORT_NOT_OPENED", async () => {
    server.use(
      http.get(`${BASE}/file`, pdf),
      http.post(`${BASE}/review`, () =>
        HttpResponse.json(
          { status: 409, code: "REPORT_NOT_OPENED", message: "Report not opened" },
          { status: 409 }
        )
      )
    )
    renderDetail()
    await userEvent.click(button("Mở tệp báo cáo"))
    await waitFor(() => expect(button("Từ chối báo cáo").disabled).toBe(false))

    await userEvent.click(button("Từ chối báo cáo"))
    await userEvent.click(await screen.findByRole("button", { name: "Xác nhận từ chối" }))

    expect((await screen.findByRole("alert")).textContent).toContain(
      "Mở tệp báo cáo trước khi duyệt hoặc từ chối."
    )
  })
})
