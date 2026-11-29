// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import {
  AdminAllowlistWorkbench,
  OperatorLevel2Workbench,
} from "@/features/level2-inspection"
import { ResolutionReview } from "@/features/arbitration/components/resolution-review"
import {
  milestoneDetailSchema,
  type BreachCase,
} from "@/features/milestones/api/milestones"
import { BreachCasePanel } from "@/features/milestones/components/breach-case-panel"
import { AdminLevel2OrganisationsPage } from "@/routes/admin-level2-organisations-page"
import { CreateContractPage } from "@/routes/create-contract-page"
import { OperatorLevel2Page } from "@/routes/operator-level2-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"
import { initialBreachCases, initialDetails } from "../src/mocks/bf04-fixtures"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  patch: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "22222222-2222-4222-8222-222222222222",
  apiClient: {
    get: stub.get,
    post: stub.post,
    patch: stub.patch,
  },
}))

vi.mock("@/features/organization", () => ({
  useOrganizationPermissions: () => ({
    canCreateOrSign: true,
    verified: true,
  }),
}))

vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => (
    <>{children}</>
  ),
}))

function wrap(node: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>{node}</QueryClientProvider>
    </ToastProvider>
  )
}

beforeEach(() => {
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
  stub.get.mockReset()
  stub.post.mockReset()
  stub.patch.mockReset()
  useAuthStore.setState({
    authenticated: true,
    userId: "user-1",
    roles: ["SELLER"],
    status: "ready",
  })
})
afterEach(cleanup)

describe("Level 2 FE screens (1, 2, 3, 4 and role guards)", () => {
  it("Screen 1: hides Level 2 radio card when level2InspectorOrg is null", async () => {
    const details = initialDetails()
    const detail = milestoneDetailSchema.parse(
      details.find((d) => d.milestone.milestoneIndex === 9)
    )
    const openBreach: BreachCase = {
      ...initialBreachCases().find(
        (b) => b.breachCaseId === detail.breachCaseId
      )!,
      status: "RESOLVED",
      decisionSource: "INSPECTOR_L1_5",
      finalBreachingRole: "SELLER",
      contestStatus: "OPEN",
      contestDeadline: "2099-12-01T10:00:00Z",
    }
    stub.get.mockResolvedValue({ data: openBreach })

    wrap(
      <BreachCasePanel
        detail={detail}
        role="SELLER"
        canAct
        level2InspectorOrg={null}
      />
    )

    expect(await screen.findByText("Giám định lại cấp 1.5")).toBeTruthy()
    expect(screen.queryByText(/Giám định cấp 2 –/)).toBeNull()
    expect(screen.queryByRole("radio")).toBeNull()
  })

  it("Screen 1: offers Level 2 when org is set, requires checkbox, and sends tier + acknowledgement", async () => {
    const user = userEvent.setup()
    const details = initialDetails()
    const detail = milestoneDetailSchema.parse(
      details.find((d) => d.milestone.milestoneIndex === 9)
    )
    const openBreach: BreachCase = {
      ...initialBreachCases().find(
        (b) => b.breachCaseId === detail.breachCaseId
      )!,
      status: "RESOLVED",
      decisionSource: "INSPECTOR_L1_5",
      finalBreachingRole: "SELLER",
      contestStatus: "OPEN",
      contestDeadline: "2099-12-01T10:00:00Z",
    }
    stub.get.mockResolvedValue({ data: openBreach })
    stub.post.mockResolvedValue({ status: 204 })

    wrap(
      <BreachCasePanel
        detail={detail}
        role="SELLER"
        canAct
        level2InspectorOrg="SGS Vietnam"
      />
    )

    const l2Radio = await screen.findByRole("radio", {
      name: /Giám định cấp 2 – SGS Vietnam/,
    })
    await user.type(screen.getByLabelText(/Lý do phản đối/), "Độ ẩm sai lệch lớn")
    await user.click(l2Radio)

    const submit = screen.getByRole("button", { name: "Gửi phản đối" })
    expect((submit as HTMLButtonElement).disabled).toBe(true)

    await user.click(
      screen.getByRole("checkbox", {
        name: /Tôi hiểu giám định cấp 2 do SGS Vietnam thực hiện/,
      })
    )
    expect((submit as HTMLButtonElement).disabled).toBe(false)

    await user.click(submit)
    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        expect.stringContaining("/contest"),
        expect.objectContaining({
          reason: "Độ ẩm sai lệch lớn",
          tier: "LEVEL_2",
          level2CostAcknowledged: true,
        }),
        expect.any(Object)
      )
    })
  })

  it("Screen 2: ARBITRATOR resolution review shows Level 2 commission status read-only without party note", async () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "arb-1",
      roles: ["ARBITRATOR"],
      status: "ready",
    })
    const breach: BreachCase = {
      ...initialBreachCases()[0]!,
      contestStatus: "CONTESTED",
      contestTier: "LEVEL_2",
      computedResolution: null,
    }
    stub.get.mockImplementation(async (url: string) => {
      if (url.endsWith("/level2")) {
        return {
          data: {
            commissionId: "33000000-0000-4000-8000-000000000001",
            org: "SGS Vietnam",
            status: "CASE_ID_CONFIRMED",
            requestedAt: "2026-11-29T08:00:00Z",
            reportDueAt: "2026-12-12T10:00:00Z",
            caseId: "SGS-2026-091",
            confirmedAt: null,
          },
        }
      }
      return {
        data: initialDetails()[0],
      }
    })

    wrap(
      <MemoryRouter>
        <ResolutionReview breachCase={breach} />
      </MemoryRouter>
    )

    expect(
      await screen.findByText("SGS Vietnam đã nhận hồ sơ (mã SGS-2026-091)")
    ).toBeTruthy()
    expect(
      screen.queryByText(/gửi đồng thời tới bạn, bên kia và hòm thư/)
    ).toBeNull()
  })

  it("Screen 3: ADMIN adds, edits (name disabled), and stops an allowlist organisation", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "adm-1",
      roles: ["ADMIN"],
      status: "ready",
    })
    stub.get.mockResolvedValue({
      data: [
        {
          organisationId: "org-1",
          name: "SGS Vietnam",
          active: true,
          requestEmail: "agri@sgs.example",
          certificateNumber: "VILAS-0142",
          lookupSource: "BOA_VIAS",
          note: null,
          addedAt: "2026-11-01T03:00:00Z",
        },
      ],
    })
    stub.post.mockResolvedValue({
      data: {
        organisationId: "org-2",
        name: "Intertek VN",
        active: true,
        requestEmail: "agri@intertek.example",
        certificateNumber: "ILAC-77",
        lookupSource: "ILAC",
        note: null,
        addedAt: "2026-11-30T00:00:00Z",
      },
    })
    stub.patch.mockResolvedValue({
      data: {
        organisationId: "org-1",
        name: "SGS Vietnam",
        active: false,
        requestEmail: "agri@sgs.example",
        certificateNumber: "VILAS-0142",
        lookupSource: "BOA_VIAS",
        note: null,
        addedAt: "2026-11-01T03:00:00Z",
      },
    })

    wrap(<AdminAllowlistWorkbench />)

    expect(await screen.findAllByText("SGS Vietnam")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Thêm tổ chức cấp 2" }))
    await user.type(screen.getByLabelText(/Tên tổ chức/), "Intertek VN")
    await user.type(
      screen.getByLabelText(/Email nhận yêu cầu giám định/),
      "agri@intertek.example"
    )
    await user.type(
      screen.getByLabelText(/Số chứng nhận công nhận/),
      "ILAC-77"
    )
    await user.click(screen.getByRole("button", { name: "Thêm mới" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/inspections/level2-organisations",
        expect.objectContaining({
          name: "Intertek VN",
          requestEmail: "agri@intertek.example",
        }),
        expect.any(Object)
      )
    })

    await user.click(screen.getAllByRole("button", { name: "Sửa" })[0]!)
    expect(
      (screen.getByLabelText(/Tên tổ chức/) as HTMLInputElement).disabled
    ).toBe(true)
    await user.click(screen.getByRole("button", { name: "Huỷ" }))

    await user.click(screen.getAllByRole("button", { name: "Ngừng dùng" })[0]!)
    await user.click(screen.getByRole("button", { name: "Xác nhận ngừng dùng" }))
    await waitFor(() => {
      expect(stub.patch).toHaveBeenCalledWith(
        "/api/v1/inspections/level2-organisations/org-1",
        { active: false },
        expect.any(Object)
      )
    })
  })

  it("Screen 4: OPERATOR confirms case id, reviews auto-matched report, and handles 409 conflict refetch", async () => {
    const user = userEvent.setup()
    useAuthStore.setState({
      authenticated: true,
      userId: "op-1",
      roles: ["OPERATOR"],
      status: "ready",
    })
    stub.get.mockImplementation(async (url: string) => {
      if (url.endsWith("/email-notices")) {
        return {
          data: [
            {
              emailNoticeId: "notice-1",
              senderDomain: "sgs.example",
              spfDkimResult: "PASS",
              subject: "Ack SGS-2026-091",
              snippet: "Case SGS-2026-091 received",
              receivedAt: "2026-11-29T09:00:00Z",
              suggestedCommissionId: "comm-1",
              suggestedCaseId: "SGS-2026-091",
              handled: false,
            },
          ],
        }
      }
      if (url.endsWith("/commissions")) {
        return {
          data: [
            {
              commissionId: "comm-1",
              contractId: "c1111111-1111-4111-8111-111111111111",
              milestoneId: "m1111111-1111-4111-8111-111111111111",
              org: "SGS Vietnam",
              status: "REQUESTED",
              requestedAt: "2026-11-29T08:00:00Z",
              reportDueAt: "2026-12-12T08:00:00Z",
              caseId: null,
            },
          ],
        }
      }
      if (url.endsWith("/reports")) {
        return {
          data: [
            {
              reportId: "rep-1",
              fileId: "file-1",
              reportFileHash: "a".repeat(64),
              receivedAt: "2026-11-29T10:00:00Z",
              senderDomain: "sgs.example",
              spfDkimResult: "PASS",
              subject: "Final Report SGS-2026-091",
              commissionId: "comm-1",
              contractId: "c1111111-1111-4111-8111-111111111111",
              milestoneId: "m1111111-1111-4111-8111-111111111111",
            },
          ],
        }
      }
      return { data: [] }
    })
    stub.post.mockImplementation(async (url: string) => {
      if (url.endsWith("/case-id")) {
        return {
          data: {
            commissionId: "comm-1",
            contractId: "c1111111-1111-4111-8111-111111111111",
            milestoneId: "m1111111-1111-4111-8111-111111111111",
            org: "SGS Vietnam",
            status: "CASE_ID_CONFIRMED",
            requestedAt: "2026-11-29T08:00:00Z",
            reportDueAt: "2026-12-12T08:00:00Z",
            caseId: "SGS-2026-091",
          },
        }
      }
      throw {
        isAxiosError: true,
        response: {
          status: 409,
          data: { status: 409, code: "REPORT_STATE_CONFLICT", message: "changed" },
        },
      }
    })

    wrap(<OperatorLevel2Workbench />)

    expect(
      await screen.findByText(/Gợi ý hệ thống: case-id SGS-2026-091/)
    ).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Xác nhận mã hồ sơ" }))
    await user.click(
      screen.getAllByRole("button", { name: "Xác nhận mã hồ sơ" }).pop()!
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/inspections/level2/commissions/comm-1/case-id",
        { caseId: "SGS-2026-091", emailNoticeId: "notice-1" },
        expect.any(Object)
      )
    })

    await user.click(screen.getByRole("tab", { name: "Báo cáo chờ duyệt" }))
    expect(
      (await screen.findAllByText(/không thể đổi sang hồ sơ khác/i)).length
    ).toBeGreaterThan(0)
    expect(screen.queryByLabelText("Chọn hồ sơ yêu cầu giám định")).toBeNull()

    await user.type(screen.getAllByLabelText(/Khối lượng thực cân/)[0]!, "1000")
    await user.type(screen.getAllByLabelText(/Khối lượng đạt chuẩn/)[0]!, "950")
    await user.click(screen.getAllByRole("button", { name: "Duyệt báo cáo" })[0]!)

    expect(
      (await screen.findAllByText("Báo cáo hoặc hồ sơ đã thay đổi, tải lại"))
        .length
    ).toBeGreaterThan(0)
  })

  it("Screen 4 (manual upload tab): uploads report file for selected commission and submits normalized result", async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 })
    useAuthStore.setState({
      authenticated: true,
      userId: "op-1",
      roles: ["OPERATOR"],
      status: "ready",
    })
    stub.get.mockImplementation(async (url: string) => {
      if (url.endsWith("/commissions")) {
        return {
          data: [
            {
              commissionId: "comm-1",
              contractId: "c1111111-1111-4111-8111-111111111111",
              milestoneId: "m1111111-1111-4111-8111-111111111111",
              org: "SGS Vietnam",
              status: "CASE_ID_CONFIRMED",
              requestedAt: "2026-11-29T08:00:00Z",
              reportDueAt: "2026-12-12T08:00:00Z",
              caseId: "SGS-101",
            },
          ],
        }
      }
      return { data: [] }
    })
    stub.post.mockImplementation(async (url: string) => {
      if (url.endsWith("/manual-report-files")) {
        return {
          data: {
            fileId: "9a000000-0000-4000-8000-000000000001",
            status: "READY",
          },
        }
      }
      return { status: 201 }
    })

    wrap(<OperatorLevel2Workbench />)

    await user.click(screen.getByRole("tab", { name: "Tải lên thủ công" }))
    await user.click(await screen.findByRole("combobox", { name: /Hồ sơ yêu cầu giám định/ }))
    await user.click(await screen.findByText(/SGS Vietnam · HĐ c1111111/))

    expect(screen.getByText(/Tổ chức giám định theo hợp đồng:/)).toBeTruthy()
    const file = new File(["pdf-bytes"], "manual-report.pdf", {
      type: "application/pdf",
    })
    await user.upload(
      screen.getByLabelText(/Tệp báo cáo giám định/),
      file
    )
    expect(await screen.findByText(/fileId: 9a000000-0000-4000-8000-000000000001/)).toBeTruthy()

    await user.type(screen.getByLabelText(/Khối lượng thực cân/), "9800")
    await user.type(screen.getByLabelText(/Khối lượng đạt chuẩn/), "9600")
    await user.click(screen.getByRole("button", { name: "Xác nhận & duyệt báo cáo" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/admin/inspections/level2/commissions/comm-1/manual-reports",
        expect.objectContaining({
          fileId: "9a000000-0000-4000-8000-000000000001",
          normalizedResult: expect.objectContaining({
            measuredQuantityKg: 9800,
            acceptedQuantityKg: 9600,
          }),
        }),
        expect.any(Object)
      )
    })
  })

  it("Screen 3b: offer form lists only active allowlist organisations plus Không chọn", async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 })
    useAuthStore.setState({
      authenticated: true,
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
    })
    stub.get.mockImplementation(async (url: string) => {
      if (url.startsWith("/api/v1/listings/")) {
        return {
          data: {
            listingId: "listing-1",
            listingVersionToken: "v1",
            sellerId: "seller-2",
            productName: "Cà phê Robusta",
            commodity: "COFFEE",
            askingUnitPrice: "95000.00",
            quantityAvailable: 5000,
            minOrderQuantity: 500,
            status: "AVAILABLE",
            regionText: "Đắk Lắk",
            warehouseLocation: "Buôn Ma Thuột",
            declaredQualitySpec: {
              commodity: "COFFEE",
              type: "ROBUSTA",
              moisturePercent: 12.5,
              foreignMatterPercent: 0.5,
              blackBrokenBeansPercent: 5,
            },
            plots: [],
          },
        }
      }
      if (url === "/api/v1/inspections/level2-organisations") {
        return {
          data: [
            {
              organisationId: "org-1",
              name: "SGS Vietnam",
              active: true,
              requestEmail: null,
              certificateNumber: null,
              lookupSource: null,
              note: null,
              addedAt: "2026-11-01T03:00:00Z",
            },
            {
              organisationId: "org-2",
              name: "Inactive Org",
              active: false,
              requestEmail: null,
              certificateNumber: null,
              lookupSource: null,
              note: null,
              addedAt: "2026-11-01T03:00:00Z",
            },
          ],
        }
      }
      return { data: [] }
    })

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <ToastProvider>
        <QueryClientProvider client={client}>
          <MemoryRouter initialEntries={["/contracts/new?listingId=listing-1"]}>
            <Routes>
              <Route path="/contracts/new" element={<CreateContractPage />} />
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>
      </ToastProvider>
    )

    const combo = await screen.findByRole("combobox", {
      name: /Tổ chức giám định cấp 2/,
    })
    await user.click(combo)
    expect(await screen.findByText("SGS Vietnam")).toBeTruthy()
    expect(screen.queryByText("Inactive Org")).toBeNull()
  })

  it("enforces role guards on ADMIN allowlist and OPERATOR Level 2 routes (no ADMIN fallback)", () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "adm-1",
      roles: ["ADMIN"],
      status: "ready",
    })
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <ToastProvider>
        <QueryClientProvider client={client}>
          <MemoryRouter initialEntries={["/operations/level2"]}>
            <Routes>
              <Route element={<RequireRole roles={["OPERATOR"]} />}>
                <Route path="/operations/level2" element={<OperatorLevel2Page />} />
              </Route>
              <Route element={<RequireRole roles={["ADMIN"]} />}>
                <Route
                  path="/admin/level2-organisations"
                  element={<AdminLevel2OrganisationsPage />}
                />
              </Route>
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>
      </ToastProvider>
    )
    expect(screen.getByText(/chưa có vai trò phù hợp/i)).toBeTruthy()
  })
})
