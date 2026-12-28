// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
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
  FALLBACK_NOTIFICATION_COPY,
  NOTIFICATION_TYPE_COPY,
  NotificationListPanel,
  NotificationPreferencesCard,
  getNotificationAvailableActions,
  notificationCopy,
  notificationTarget,
} from "@/features/notifications"
import {
  notificationHandlers,
  resetNotificationMocks,
} from "@/mocks/handlers/notifications"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer(...notificationHandlers)

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  resetNotificationMocks()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderWithProviders(
  ui: React.ReactNode,
  roles: AppRole[] = ["BUYER"]
) {
  useAuthStore.setState({
    authenticated: true,
    userId: "11111111-1111-4111-8111-111111111111",
    roles,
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

const ALL_SPEC_TYPES = [
  // D167
  "CONTRACT_MUTUAL_REPLACEMENT",
  "CONTRACT_TERMINATED_FOR_FORCE_MAJEURE",
  "CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE",
  "CONTRACT_OFFER_RECEIVED",
  "CONTRACT_TERMS_REVISED",
  "CONTRACT_SIGNATURE_RECORDED",
  "CONTRACT_ANCHOR",
  "CONTRACT_ACTIVATED",
  "CONTRACT_ACTIVATION_FAILED",
  "ACTIVATION_CANCEL_REQUESTED",
  "CONTRACT_FINAL_PDF",
  "OFFER_WITHDRAWN",
  "MUTUAL_TERMINATION_PROPOSED",
  "MUTUAL_REPLACEMENT_PROPOSED",
  "CONTRACT_MUTUAL_TERMINATION",
  "CONTRACT_TERMINATED_FOR_BREACH",
  "CONTRACT_COMPLETED",
  "MILESTONE_FUNDING_REMINDER",
  "MILESTONE_FUNDING_FAILED",
  "MILESTONE_FUNDING_CURE_DEADLINE",
  "MILESTONE_WEIGHED",
  "MILESTONE_BUYER_RECEIVE_REMINDER",
  "MILESTONE_CONFIRMED",
  "MILESTONE_ANCHOR",
  "MILESTONE_LEVEL2_OPTOUT_REQUESTED",
  "MILESTONE_PROVISIONAL_LEVEL2",
  "MILESTONE_FLAGGED",
  "MILESTONE_FORCE_MAJEURE",
  "BREACH_NOTICE",
  "REMEDY_FINALIZED",
  "MILESTONE_PENALTY",
  "LEVEL1_5_INSPECTOR_ASSIGNED",
  "LEVEL1_5_INSPECTOR_CANCELLED",
  "USER_KYC_RESULT",
  "PLOT_EVIDENCE_REQUESTED",
  "CATEGORY_APPROVED",
  "CATEGORY_REJECTED",
  "LISTING_MODERATION",
  "ORGANIZATION_INVITATION",
  "ORGANIZATION_AUTHORITY_GRANTED",
  "ORGANIZATION_AUTHORIZATION_EXPIRING_7_DAYS",
  "ORGANIZATION_AUTHORIZATION_EXPIRING_2_DAYS",
  "ORGANIZATION_AUTHORIZATION_EXPIRED",
  "ORGANIZATION_CONTRACT_SIGNED_ON_BEHALF",
  "ORGANIZATION_NO_SIGNER_LEFT",
  "ORGANIZATION_MEMBER_REMOVED",
] as const

describe("Notification type copy and target links", () => {
  it("provides dedicated Vietnamese copy for every spec §3.1 type", () => {
    expect(Object.keys(NOTIFICATION_TYPE_COPY).sort()).toEqual(
      [...ALL_SPEC_TYPES].sort()
    )
    for (const type of ALL_SPEC_TYPES) {
      const copy = notificationCopy(type)
      expect(copy, type).not.toEqual(FALLBACK_NOTIFICATION_COPY)
      expect(copy.title.length, type).toBeGreaterThan(0)
      expect(copy.description.length, type).toBeGreaterThan(0)
      expect(copy.categoryLabel.length, type).toBeGreaterThan(0)
    }
  })

  it("falls back to generic copy for unknown notification types", () => {
    expect(notificationCopy("SOME_FUTURE_EVENT")).toEqual(
      FALLBACK_NOTIFICATION_COPY
    )
    expect(notificationCopy("CONTRACT_OFFERED")).toEqual(
      FALLBACK_NOTIFICATION_COPY
    )
  })

  it("resolves target links for contract, milestone, non-contract types and inspector", () => {
    const contractId = "a1000000-0000-4000-8000-000000000001"
    const milestoneId = "b1000000-0000-4000-8000-000000000001"

    expect(
      notificationTarget(
        { type: "MILESTONE_WEIGHED", contractId, milestoneId },
        ["BUYER"]
      )
    ).toEqual({
      href: `/contracts/${contractId}/milestones/${milestoneId}`,
      label: "Xem đợt giao",
    })

    expect(
      notificationTarget(
        { type: "CONTRACT_OFFER_RECEIVED", contractId, milestoneId: null },
        ["SELLER"]
      )
    ).toEqual({
      href: `/contracts/${contractId}`,
      label: "Xem hợp đồng",
    })

    expect(
      notificationTarget(
        { type: "LEVEL1_5_INSPECTOR_ASSIGNED", contractId, milestoneId },
        ["INSPECTOR"]
      )
    ).toEqual({
      href: "/inspections",
      label: "Xem giám định",
    })

    expect(
      notificationTarget(
        { type: "USER_KYC_RESULT", contractId: null, milestoneId: null },
        ["BUYER"]
      )
    ).toEqual({ href: "/account", label: "Xem hồ sơ" })

    expect(
      notificationTarget(
        {
          type: "PLOT_EVIDENCE_REQUESTED",
          contractId: null,
          milestoneId: null,
        },
        ["SELLER"]
      )
    ).toEqual({ href: "/seller/plots", label: "Xem lô đất" })

    expect(
      notificationTarget(
        { type: "CATEGORY_APPROVED", contractId: null, milestoneId: null },
        ["SELLER"]
      )
    ).toEqual({ href: "/seller/listings", label: "Xem tin bán" })

    expect(
      notificationTarget(
        { type: "CATEGORY_REJECTED", contractId: null, milestoneId: null },
        ["SELLER"]
      )
    ).toEqual({ href: "/seller/listings", label: "Xem tin bán" })

    expect(
      notificationTarget(
        { type: "LISTING_MODERATION", contractId: null, milestoneId: null },
        ["SELLER"]
      )
    ).toEqual({ href: "/seller/listings", label: "Xem tin bán" })

    expect(
      notificationTarget(
        {
          type: "ORGANIZATION_INVITATION",
          contractId: null,
          milestoneId: null,
        },
        ["BUYER"]
      )
    ).toEqual({ href: "/workspace/organization", label: "Xem tổ chức" })

    expect(
      getNotificationAvailableActions(
        {
          type: "USER_KYC_RESULT",
          readAt: null,
          contractId: null,
          milestoneId: null,
        },
        true,
        ["BUYER"]
      )
    ).toEqual({ canMarkRead: true, canOpenTarget: true })
  })
})

describe("In-app Notifications & Email Preferences UI", () => {
  it("lists notifications, filters unread, links non-contract items, and marks all read", async () => {
    const user = userEvent.setup()
    renderWithProviders(<NotificationListPanel />)

    expect(await screen.findByText("2 chưa đọc")).toBeTruthy()
    expect(screen.getByText("Bên bán đã cân hàng")).toBeTruthy()
    expect(screen.getByText("Đã có kết quả xét duyệt hồ sơ")).toBeTruthy()

    const kycLink = screen.getByRole("link", { name: "Xem hồ sơ" })
    expect(kycLink.getAttribute("href")).toBe("/account")

    await user.click(screen.getByRole("tab", { name: "Chưa đọc" }))
    expect(
      await screen.findByText("Điều khoản hợp đồng đã thay đổi")
    ).toBeTruthy()
    expect(screen.queryByText("Đã có kết quả xét duyệt hồ sơ")).toBeNull()

    await user.click(screen.getByRole("button", { name: "Đánh dấu đọc hết" }))
    expect(await screen.findByText("Đã đọc hết")).toBeTruthy()
    expect(
      await screen.findByText("Không có thông báo chưa đọc")
    ).toBeTruthy()
  })

  it("links contract notifications to /inspections when viewer is INSPECTOR", async () => {
    renderWithProviders(<NotificationListPanel />, ["INSPECTOR"])

    const inspectionLinks = await screen.findAllByRole("link", {
      name: "Xem giám định",
    })
    expect(inspectionLinks.length).toBeGreaterThan(0)
    for (const link of inspectionLinks) {
      expect(link.getAttribute("href")).toBe("/inspections")
    }
  })

  it("shows error state when list call fails", async () => {
    server.use(
      http.get("*/api/v1/notifications/mine", () =>
        HttpResponse.json(
          {
            timestamp: new Date().toISOString(),
            status: 503,
            error: "Service Unavailable",
            code: "SERVICE_UNAVAILABLE",
            message: "Down",
            path: "/api/v1/notifications/mine",
            traceId: "t-1",
          },
          { status: 503 }
        )
      )
    )
    renderWithProviders(<NotificationListPanel />)
    expect(
      await screen.findByText("Chưa tải được danh sách thông báo")
    ).toBeTruthy()
  })

  it("loads and updates email preferences with updated mandatory notice and reuses Idempotency-Key on retry", async () => {
    const user = userEvent.setup()
    const seenKeys: string[] = []
    let failOnce = true

    server.use(
      http.put("*/api/v1/notifications/preferences", async ({ request }) => {
        seenKeys.push(request.headers.get("Idempotency-Key") ?? "")
        if (failOnce) {
          failOnce = false
          return HttpResponse.json(
            {
              timestamp: new Date().toISOString(),
              status: 503,
              error: "Service Unavailable",
              code: "TEMPORARY_FAILURE",
              message: "Try again",
              path: "/api/v1/notifications/preferences",
              traceId: "t-2",
            },
            { status: 503 }
          )
        }
        const body = await request.json()
        return HttpResponse.json(body)
      })
    )

    renderWithProviders(<NotificationPreferencesCard />)

    expect(
      await screen.findByText(
        "Mã OTP, thông báo pháp lý và email có thời hạn xử lý luôn được gửi, không thể tắt."
      )
    ).toBeTruthy()

    const deliveryCheckbox = await screen.findByRole("checkbox", {
      name: /Giao hàng từng đợt/i,
    })
    expect(deliveryCheckbox.getAttribute("aria-checked")).toBe("true")

    await user.click(deliveryCheckbox)
    expect(
      await screen.findByText(
        "Dịch vụ thông báo đang tạm gián đoạn. Vui lòng thử lại sau."
      )
    ).toBeTruthy()

    await user.click(deliveryCheckbox)
    expect(
      await screen.findByText("Đã tắt email nhóm Giao hàng từng đợt")
    ).toBeTruthy()

    expect(seenKeys).toHaveLength(2)
    expect(seenKeys[0]).toBeTruthy()
    expect(seenKeys[1]).toBe(seenKeys[0])
  })
})
