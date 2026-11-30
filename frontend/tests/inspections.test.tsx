// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { buildInspectionSubmissionBody } from "@/features/inspections"
import { InspectorReportPage } from "@/routes/inspector-report-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({
  post: vi.fn(),
  get: vi.fn(),
  ensureFreshLogin: vi.fn(),
  handleStepUpError: vi.fn(),
  consumeIntent: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "22222222-2222-4222-8222-222222222222",
  apiClient: { post: stub.post, get: stub.get },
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

function show(
  path = "/inspections/44444444-4444-4444-8444-444444444444/10000000-0000-4000-8000-000000000001"
) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route element={<RequireRole roles={["INSPECTOR"]} />}>
              <Route path="/inspections" element={<InspectorReportPage />} />
              <Route
                path="/inspections/:contractId/:milestoneId"
                element={<InspectorReportPage />}
              />
            </Route>
            <Route path="*" element={<p>other page</p>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

const assignment = {
  commissionId: "c1500000-0000-4000-8000-000000000001",
  contractId: "55555555-5555-4555-8555-555555555555",
  milestoneId: "20000000-0000-4000-8000-000000000002",
  assignedAt: "2026-11-29T01:00:00Z",
  reportDueAt: "2026-12-02T01:00:00Z",
  endedAt: null,
  status: "PENDING",
}

beforeEach(() => {
  stub.post.mockReset()
  stub.get.mockReset().mockResolvedValue({ data: [] })
  stub.ensureFreshLogin.mockReset().mockResolvedValue(true)
  stub.handleStepUpError.mockReset().mockResolvedValue(false)
  stub.consumeIntent.mockReset()
  useAuthStore.setState({
    authenticated: true,
    userId: "insp-1",
    roles: ["INSPECTOR"],
    status: "ready",
  })
})
afterEach(cleanup)

describe("Inspector report submission (BF-04 step 15)", () => {
  it("omits inconclusiveReasons when COMPLETE and includes array when INCONCLUSIVE", () => {
    const complete = buildInspectionSubmissionBody({
      reportFileId: "9f000000-0000-4000-8000-000000000001",
      measuredQuantityKg: 1000,
      acceptedQuantityKg: 950,
      measurementStatus: "COMPLETE",
      coffeeType: "ROBUSTA",
      moisturePercent: 12,
      foreignMatterPercent: 0.5,
      blackBrokenBeansPercent: 2,
      determinedAt: "2026-11-29T10:00:00Z",
    })
    expect(
      Object.hasOwn(complete.normalizedResult, "inconclusiveReasons")
    ).toBe(false)

    const inconclusive = buildInspectionSubmissionBody({
      reportFileId: "9f000000-0000-4000-8000-000000000001",
      measuredQuantityKg: 1000,
      acceptedQuantityKg: 0,
      measurementStatus: "INCONCLUSIVE",
      coffeeType: "ROBUSTA",
      moisturePercent: 12,
      foreignMatterPercent: 0.5,
      blackBrokenBeansPercent: 2,
      inconclusiveReasons: ["  Mẫu bị trộn lẫn  "],
      determinedAt: "2026-11-29T10:00:00Z",
    })
    expect(inconclusive.normalizedResult.inconclusiveReasons).toEqual([
      "Mẫu bị trộn lẫn",
    ])
  })

  it("lists the inspector's assignments from #749 and fills the ids on Chọn", async () => {
    stub.get.mockResolvedValueOnce({
      data: [
        assignment,
        {
          ...assignment,
          commissionId: "c1500000-0000-4000-8000-000000000003",
          milestoneId: "20000000-0000-4000-8000-000000000003",
          endedAt: "2026-11-20T01:00:00Z",
          status: "SUBMITTED",
        },
      ],
    })
    show("/inspections")
    expect(await screen.findByText("Chờ nộp biên bản")).toBeTruthy()
    expect(screen.getByText("Đã nộp")).toBeTruthy()
    expect(stub.get).toHaveBeenCalledWith("/api/v1/inspector/assignments", {
      signal: expect.anything(),
    })
    expect(screen.getAllByRole("button", { name: "Chọn" })).toHaveLength(1)
    await userEvent.setup().click(screen.getByRole("button", { name: "Chọn" }))
    expect(
      (screen.getByLabelText(/Mã hợp đồng/) as HTMLInputElement).value
    ).toBe(assignment.contractId)
    expect(
      (screen.getByLabelText(/Mã đợt giao/) as HTMLInputElement).value
    ).toBe(assignment.milestoneId)
  })

  it("blocks OPERATOR without INSPECTOR role", () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "op-1",
      roles: ["OPERATOR"],
      status: "ready",
    })
    show()
    expect(screen.getByText(/chưa có vai trò phù hợp/i)).toBeTruthy()
  })

  it("uploads report file and submits report with fresh login", async () => {
    const user = userEvent.setup()
    stub.post.mockImplementation(async (url: string) => {
      if (url.endsWith("/report-files")) {
        return {
          data: {
            fileId: "9f000000-0000-4000-8000-000000000001",
            status: "READY",
          },
        }
      }
      return { status: 201, data: undefined }
    })

    show()

    const file = new File(["pdf-bytes"], "bien-ban.pdf", {
      type: "application/pdf",
    })
    await user.upload(
      screen.getByLabelText(/Tệp biên bản giám định/),
      file
    )
    expect(await screen.findByText(/Đã quét an toàn/)).toBeTruthy()

    await user.type(screen.getByLabelText(/Khối lượng thực cân/), "9800")
    await user.type(screen.getByLabelText(/Khối lượng đạt chuẩn/), "9500")
    await user.click(
      screen.getByRole("button", { name: "Xác nhận & nộp biên bản" })
    )

    await waitFor(() => {
      expect(stub.ensureFreshLogin).toHaveBeenCalled()
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/inspections/44444444-4444-4444-8444-444444444444/milestones/10000000-0000-4000-8000-000000000001/reports",
        expect.objectContaining({
          reportFileId: "9f000000-0000-4000-8000-000000000001",
          normalizedResult: expect.objectContaining({
            resultSchemaVersion: "1.0",
            measuredQuantityKg: 9800,
            acceptedQuantityKg: 9500,
            measurementStatus: "COMPLETE",
          }),
        }),
        expect.any(Object)
      )
    })
  })
})
