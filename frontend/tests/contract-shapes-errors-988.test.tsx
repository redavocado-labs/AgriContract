// @vitest-environment jsdom
import { AxiosError, AxiosHeaders } from "axios"
import { cleanup, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { http, HttpResponse } from "msw"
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
import { z } from "zod"

import { listMyConsentHistory } from "@/features/consents"
import { conversationError } from "@/features/conversations"
import { eudrError, listEvidencePackagesForOperator } from "@/features/eudr"
import {
  approveOrganizationReview,
  organizationError,
  revokeMemberAuthorization,
  setMemberTradePermission,
} from "@/features/organization"
import { rfqError } from "@/features/rfq"
import { consentHandlers, resetConsentMocks } from "@/mocks/handlers/consents"
import { eudrHandlers, resetEudrMockStore } from "@/mocks/handlers/eudr"
import {
  organizationHandlers,
  resetOrganizationMockStore,
} from "@/mocks/handlers/organizations"
import { OperatorOrganizationsPage } from "@/routes/operator-organizations-page"
import { OrganizationTeamPage } from "@/routes/organization-team-page"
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

const server = setupServer(
  ...organizationHandlers,
  ...consentHandlers,
  ...eudrHandlers
)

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
  resetOrganizationMockStore()
  resetConsentMocks()
  resetEudrMockStore()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function makeAxiosEnvelopeError(
  status: number,
  code: string,
  message = "Raw English backend error"
) {
  const headers = new AxiosHeaders()
  return new AxiosError("Request failed", "ERR_BAD_RESPONSE", undefined, undefined, {
    status,
    statusText: "Error",
    headers,
    config: { headers },
    data: {
      timestamp: "2026-12-22T00:00:00Z",
      status,
      error: "Error",
      code,
      message,
      path: "/api/v1/test",
      traceId: "trace-988",
    },
  })
}

function renderOrgRoute(
  path: string,
  role: "BUYER" | "OPERATOR",
  userId: string
) {
  useAuthStore.setState({
    authenticated: true,
    userId,
    roles: [role],
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route
              path="/workspace/organization"
              element={<OrganizationTeamPage />}
            />
            <Route
              path="/operations/organizations"
              element={<OperatorOrganizationsPage />}
            />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe("Error mappers by code and status fallback (#988, C-06)", () => {
  it("conversationError maps known code, status fallback, and hides raw English/ZodError", () => {
    expect(
      conversationError(
        makeAxiosEnvelopeError(409, "CONVERSATION_READ_ONLY", "Conversation 1 is read-only")
      )
    ).toContain("chỉ đọc")
    expect(
      conversationError(makeAxiosEnvelopeError(409, "UNKNOWN_CODE_XYZ", "English leak"))
    ).not.toContain("English leak")
    expect(
      conversationError(makeAxiosEnvelopeError(404, "UNKNOWN_CODE_XYZ"))
    ).toContain("Không tìm thấy")
    const zodErr = z.object({ id: z.string() }).safeParse({}).error
    expect(conversationError(zodErr)).not.toContain("Required")
  })

  it("rfqError maps known code, status fallback, and hides raw English/ZodError", () => {
    expect(
      rfqError(makeAxiosEnvelopeError(409, "RFQ_OPEN_LIMIT", "Limit exceeded"))
    ).toContain("giới hạn")
    expect(
      rfqError(makeAxiosEnvelopeError(400, "UNKNOWN_RFQ_CODE", "Bad field"))
    ).not.toContain("Bad field")
    expect(
      rfqError(makeAxiosEnvelopeError(503, "UNKNOWN_RFQ_CODE"))
    ).toContain("gặp sự cố")
    const zodErr = z.object({ id: z.string() }).safeParse({}).error
    expect(rfqError(zodErr)).not.toContain("Required")
  })

  it("organizationError maps known code, status fallback, and hides raw English/ZodError", () => {
    expect(
      organizationError(makeAxiosEnvelopeError(409, "SAME_OPERATOR", "Same operator"))
    ).toContain("bước 1")
    expect(
      organizationError(makeAxiosEnvelopeError(403, "UNKNOWN_ORG_CODE", "Forbidden"))
    ).not.toContain("Forbidden")
    expect(
      organizationError(makeAxiosEnvelopeError(401, "UNKNOWN_ORG_CODE"))
    ).toContain("hết hạn")
    const zodErr = z.object({ id: z.string() }).safeParse({}).error
    expect(organizationError(zodErr)).not.toContain("Required")
  })

  it("eudrError maps known code, status fallback, and hides raw English/ZodError", () => {
    expect(
      eudrError(
        makeAxiosEnvelopeError(400, "IMAGERY_EVIDENCE_REQUIRED", "Need imagery")
      )
    ).toContain("ảnh vệ tinh")
    expect(
      eudrError(makeAxiosEnvelopeError(409, "UNKNOWN_EUDR_CODE", "Conflict"))
    ).not.toContain("Conflict")
    expect(
      eudrError(makeAxiosEnvelopeError(500, "UNKNOWN_EUDR_CODE"))
    ).toContain("gặp sự cố")
    const zodErr = z.object({ id: z.string() }).safeParse({}).error
    expect(eudrError(zodErr)).not.toContain("Required")
  })
})

describe("Contract request/response shapes (#988)", () => {
  it("setMemberTradePermission sends {granted: boolean} (#988)", async () => {
    let capturedBody: unknown = null
    server.use(
      http.put(
        "*/api/v1/organizations/me/members/:userId/trade-permission",
        async ({ request }) => {
          capturedBody = await request.json()
          return new HttpResponse(null, { status: 204 })
        }
      )
    )

    await setMemberTradePermission("00000000-0000-4000-8000-000000000011", false)
    expect(capturedBody).toEqual({ granted: false })
  })

  it("revokeMemberAuthorization sends {permissions, reason} and modal stays disabled until picked (#988)", async () => {
    let capturedBody: unknown = null
    server.use(
      http.post(
        "*/api/v1/organizations/me/members/:userId/authorization/revoke",
        async ({ request }) => {
          capturedBody = await request.json()
          return new HttpResponse(null, { status: 204 })
        }
      )
    )

    await revokeMemberAuthorization("00000000-0000-4000-8000-000000000011", {
      permissions: ["SIGN", "ADMINISTER"],
      reason: "Chuyển công tác",
    })
    expect(capturedBody).toEqual({
      permissions: ["SIGN", "ADMINISTER"],
      reason: "Chuyển công tác",
    })

    const user = userEvent.setup()
    renderOrgRoute(
      "/workspace/organization",
      "BUYER",
      "00000000-0000-4000-8000-000000000001"
    )
    expect(await screen.findByText("Trần Thị Minh Thu")).toBeTruthy()
    await user.click(screen.getAllByRole("button", { name: "Quản lý" })[0]!)
    await user.click(await screen.findByRole("menuitem", { name: "Thu hồi quyền ký" }))

    const dialog = await screen.findByRole("dialog")
    const submitBtn = within(dialog).getByRole("button", {
      name: "Xác nhận thu hồi",
    }) as HTMLButtonElement
    expect(submitBtn.disabled).toBe(true)

    await user.click(
      within(dialog).getByRole("checkbox", { name: "Quyền ký hợp đồng" })
    )
    expect(submitBtn.disabled).toBe(false)
    await user.type(
      within(dialog).getByLabelText("Lý do thu hồi (tuỳ chọn)"),
      "Hết uỷ quyền"
    )
    await user.click(submitBtn)
    expect(capturedBody).toEqual({
      permissions: ["SIGN"],
      reason: "Hết uỷ quyền",
    })
  })

  it("approveOrganizationReview sends {approve, note, overrideReason} and requires overrideReason on source mismatch (#988)", async () => {
    let capturedBody: unknown = null
    server.use(
      http.get("*/api/v1/admin/organizations/reviews", () =>
        HttpResponse.json({
          content: [
            {
              reviewId: "63000000-0000-4000-8000-000000000099",
              kind: "APPLICATION",
              stage: "WAITING_CHECKER",
              taxCode: "0316892451",
              existingOrganizationId: null,
              applicantUserId: null,
              documentIds: [],
              taxVerification: null,
              anomalySignals: ["REPRESENTATIVE_MISMATCH"],
              makerOperatorId: "op-maker",
              proposal: {
                outcome: "APPROVE",
                checks: [
                  {
                    subject: "LEGAL_REPRESENTATIVE",
                    source: "ĐKKD",
                    result: "MISMATCH",
                    checkedAt: "2026-12-20T00:00:00Z",
                  },
                ],
                requestedDocuments: [],
                reason: "Đã đối chiếu giấy tờ bản gốc.",
              },
              checkerOperatorId: null,
              createdAt: "2026-12-20T00:00:00Z",
              decidedAt: null,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      ),
      http.post(
        "*/api/v1/admin/organizations/reviews/:reviewId/approval",
        async ({ request }) => {
          capturedBody = await request.json()
          return HttpResponse.json({
            reviewId: "63000000-0000-4000-8000-000000000099",
            kind: "APPLICATION",
            stage: "APPROVED",
            taxCode: "0316892451",
            existingOrganizationId: null,
            applicantUserId: null,
            documentIds: [],
            taxVerification: null,
            anomalySignals: ["REPRESENTATIVE_MISMATCH"],
            makerOperatorId: "op-maker",
            proposal: null,
            checkerOperatorId: "op-checker",
            createdAt: "2026-12-20T00:00:00Z",
            decidedAt: "2026-12-22T00:00:00Z",
          })
        }
      )
    )

    await approveOrganizationReview("63000000-0000-4000-8000-000000000099", {
      approve: true,
      note: "Đã kiểm tra",
      overrideReason: "Sổ thuế chưa cập nhật kịp sau đổi đại diện",
    })
    expect(capturedBody).toEqual({
      approve: true,
      note: "Đã kiểm tra",
      overrideReason: "Sổ thuế chưa cập nhật kịp sau đổi đại diện",
    })

    const user = userEvent.setup()
    renderOrgRoute("/operations/organizations", "OPERATOR", "op-checker-2")
    const overrideInput = await screen.findByLabelText(
      /Lý do duyệt dù dữ liệu nguồn không khớp/
    )
    const approveBtn = screen.getByRole("button", {
      name: "Phê duyệt đề xuất (Bước 2)",
    }) as HTMLButtonElement
    expect(approveBtn.disabled).toBe(true)

    await user.type(overrideInput, "Bản gốc ĐKKD mới cấp đã khớp")
    expect(approveBtn.disabled).toBe(false)
    await user.click(approveBtn)
    expect(capturedBody).toEqual({
      approve: true,
      note: null,
      overrideReason: "Bản gốc ĐKKD mới cấp đã khớp",
    })
  })

  it("listMyConsentHistory parses ConsentRecordPage (#988)", async () => {
    const page = await listMyConsentHistory({ page: 0, size: 2 })
    expect(page.page).toBe(0)
    expect(page.size).toBe(2)
    expect(page.totalElements).toBeGreaterThanOrEqual(3)
    expect(page.content).toHaveLength(2)
  })

  it("listEvidencePackagesForOperator parses EvidencePackagePage (#988)", async () => {
    const page = await listEvidencePackagesForOperator({ page: 0, size: 20 })
    expect(page.page).toBe(0)
    expect(page.size).toBe(20)
    expect(page.totalElements).toBeGreaterThanOrEqual(1)
    expect(page.content.length).toBeGreaterThanOrEqual(1)
  })
})
