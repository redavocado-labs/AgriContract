// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import {
  afterAll,
  afterEach,
  beforeAll,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import {
  availableCategoryActions,
  availableStaffListingAction,
  type CategoryDetail,
  type StaffListingRow,
} from "@/features/moderation"
import { OperatorCategoriesPage } from "@/routes/operator-categories-page"
import { OperatorListingsPage } from "@/routes/operator-listings-page"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { useAuthStore } from "@/shared/auth/auth-store"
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

const server = setupServer()

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function mockShell(roles: ("OPERATOR" | "ADMIN")[]) {
  return [
    http.get("*/api/v1/users/me", () =>
      HttpResponse.json({
        userId: "00000000-0000-4000-8000-000000000008",
        fullName: "Nhân sự nội bộ",
        email: "staff@agricontract.vn",
        roles,
        kycStatus: "VERIFIED",
      })
    ),
    http.get("*/api/v1/notifications/mine", () =>
      HttpResponse.json({
        unreadCount: 0,
        content: [],
        page: 0,
        size: 1,
        totalElements: 0,
        totalPages: 0,
      })
    ),
  ]
}

function renderRoute(
  initialEntry: string,
  roles: ("OPERATOR" | "ADMIN")[] = ["OPERATOR"]
) {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000008",
    roles,
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route
                path="/operations/categories"
                element={<OperatorCategoriesPage />}
              />
              <Route
                path="/operations/listings"
                element={<OperatorListingsPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe("Part G — Operator categories and listing moderation", () => {
  it("computes exact available actions per category state and listing suspension state", () => {
    const base: CategoryDetail = {
      categoryId: "c1",
      name: "Cà phê",
      status: "PENDING",
      rejectionReason: null,
      proposedBy: null,
      commodity: null,
    }
    expect(availableCategoryActions({ ...base, status: "PENDING" })).toEqual([
      "approve",
      "reject",
      "rename",
    ])
    expect(
      availableCategoryActions({
        ...base,
        status: "APPROVED",
        commodity: null,
      })
    ).toEqual(["assignCommodity", "rename", "archive"])
    expect(
      availableCategoryActions({
        ...base,
        status: "APPROVED",
        commodity: "COFFEE",
      })
    ).toEqual(["rename", "archive"])
    expect(availableCategoryActions({ ...base, status: "ARCHIVED" })).toEqual([
      "unarchive",
    ])
    expect(availableCategoryActions({ ...base, status: "REJECTED" })).toEqual(
      []
    )

    const row: StaffListingRow = {
      listingId: "l1",
      productName: "Robusta",
      sellerId: "s1",
      sellerOrgName: null,
      status: "AVAILABLE",
      suspended: false,
      createdAt: "2026-12-20T00:00:00Z",
    }
    expect(availableStaffListingAction(row)).toBe("suspend")
    expect(availableStaffListingAction({ ...row, suspended: true })).toBe(
      "unsuspend"
    )
  })

  it("handles category approve payload, reject reason validation, and DUPLICATE_CATEGORY on rename", async () => {
    let approvedBody: unknown = null
    server.use(
      ...mockShell(["OPERATOR"]),
      http.get("*/api/v1/admin/categories", () =>
        HttpResponse.json({
          content: [
            {
              categoryId: "cat-1",
              name: "Arabica mật ong",
              status: "PENDING",
              rejectionReason: null,
              proposedBy: "u-1",
              commodity: null,
              createdAt: "2026-12-20T00:00:00Z",
              productCount: 0,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      ),
      http.put("*/api/v1/admin/categories/cat-1/approve", async ({ request }) => {
        approvedBody = await request.json()
        return HttpResponse.json({
          categoryId: "cat-1",
          name: "Arabica mật ong",
          status: "APPROVED",
          rejectionReason: null,
          proposedBy: "u-1",
          commodity: "COFFEE",
        })
      }),
      http.put("*/api/v1/admin/categories/cat-1", () =>
        HttpResponse.json(
          {
            timestamp: "2026-12-24T05:00:00Z",
            status: 409,
            error: "Conflict",
            code: "DUPLICATE_CATEGORY",
            message: "Duplicate",
            path: "/api/v1/admin/categories/cat-1",
            traceId: "t1",
          },
          { status: 409 }
        )
      )
    )

    const user = userEvent.setup()
    renderRoute("/operations/categories", ["OPERATOR"])

    expect(await screen.findByText("Arabica mật ong")).toBeTruthy()

    // Reject requires a non-empty reason
    await user.click(screen.getByRole("button", { name: "Từ chối" }))
    await user.click(screen.getByRole("button", { name: "Xác nhận từ chối" }))
    expect(await screen.findByText("Vui lòng nhập lý do từ chối.")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Huỷ" }))

    // Rename maps DUPLICATE_CATEGORY accurately
    await user.click(screen.getByRole("button", { name: "Đổi tên" }))
    const input = screen.getByLabelText(/Tên danh mục mới/i)
    await user.clear(input)
    await user.type(input, "Cà phê đã lưu trữ")
    await user.click(screen.getByRole("button", { name: "Lưu tên mới" }))
    expect(
      await screen.findByText(
        "Đã có danh mục trùng tên, kể cả danh mục đã lưu trữ."
      )
    ).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Huỷ" }))

    // Approve sends { commodity: "COFFEE" }
    await user.click(
      screen.getByRole("button", { name: "Duyệt là danh mục cà phê" })
    )
    const dialog = await screen.findByRole("dialog", {
      name: "Duyệt là danh mục cà phê",
    })
    const confirmBtn = dialog.querySelectorAll("button")[1]
    expect(confirmBtn).toBeTruthy()
    await user.click(confirmBtn!)
    await waitFor(() => {
      expect(approvedBody).toEqual({ commodity: "COFFEE" })
    })
  })

  it("hides null sellerOrgName, validates reason 1–500, sends Idempotency-Key, and refetches on 409", async () => {
    let fetchCount = 0
    let sentKey: string | null = null
    let sentBody: unknown = null

    server.use(
      ...mockShell(["OPERATOR"]),
      http.get("*/api/v1/admin/listings", () => {
        fetchCount += 1
        return HttpResponse.json({
          content: [
            {
              listingId: "11110000-0000-4000-8000-000000000001",
              productName: "Robusta sàng 18 Đắk Lắk",
              sellerId: "s-1",
              sellerOrgName: null,
              status: "AVAILABLE",
              suspended: false,
              createdAt: "2026-12-20T03:00:00Z",
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        })
      }),
      http.post(
        "*/api/v1/admin/listings/11110000-0000-4000-8000-000000000001/suspend",
        async ({ request }) => {
          sentKey = request.headers.get("Idempotency-Key")
          sentBody = await request.json()
          return HttpResponse.json(
            {
              timestamp: "2026-12-24T05:00:00Z",
              status: 409,
              error: "Conflict",
              code: "LISTING_STATE_CONFLICT",
              message: "Already suspended",
              path: "/api/v1/admin/listings/11110000-0000-4000-8000-000000000001/suspend",
              traceId: "t-409",
            },
            { status: 409 }
          )
        }
      )
    )

    const user = userEvent.setup()
    renderRoute("/operations/listings", ["OPERATOR"])

    expect(await screen.findByText("Robusta sàng 18 Đắk Lắk")).toBeTruthy()
    expect(screen.getByText("Đang mở bán")).toBeTruthy()
    expect(screen.getByText("Đang hiển thị")).toBeTruthy()
    expect(screen.queryByText("null")).toBeNull()

    await user.click(screen.getByRole("button", { name: "Tạm ẩn" }))
    const dialog = await screen.findByRole("dialog", { name: "Tạm ẩn tin bán" })
    const submitBtn = Array.from(dialog.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Tạm ẩn"
    )
    expect(submitBtn).toBeTruthy()

    // Empty reason blocked client-side
    await user.click(submitBtn!)
    expect(
      await screen.findByText("Vui lòng nhập lý do từ 1 đến 500 ký tự.")
    ).toBeTruthy()

    // Valid reason hits endpoint with Idempotency-Key and handles 409 by refetching
    const beforeCount = fetchCount
    await user.type(
      screen.getByLabelText(/Lý do \(1–500 ký tự\)/i),
      "Sai thông tin chất lượng cam kết"
    )
    await user.click(submitBtn!)

    expect(
      await screen.findByText("Tin bán vừa thay đổi, đã cập nhật.")
    ).toBeTruthy()
    expect(sentKey).toBeTruthy()
    expect(sentBody).toEqual({ reason: "Sai thông tin chất lượng cam kết" })
    await waitFor(() => {
      expect(fetchCount).toBeGreaterThan(beforeCount)
    })
  })

  it("refuses ADMIN on both /operations/categories and /operations/listings", async () => {
    server.use(...mockShell(["ADMIN"]))

    const { unmount } = renderRoute("/operations/categories", ["ADMIN"])
    expect(
      await screen.findByText(/Bạn không xem được trang này/i)
    ).toBeTruthy()
    expect(screen.queryByText("Chờ duyệt")).toBeNull()

    unmount()
    renderRoute("/operations/listings", ["ADMIN"])
    expect(
      await screen.findByText(/Bạn không xem được trang này/i)
    ).toBeTruthy()
    expect(screen.queryByText("Kiểm duyệt tin bán")).toBeNull()
  })
})
