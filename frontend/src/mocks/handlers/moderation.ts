import { http, HttpResponse } from "msw"

const mockCategories = [
  {
    categoryId: "cat-1111-4111-8111-111111111111",
    name: "Cà phê Arabica Cầu Đất sơ chế mật ong",
    status: "PENDING" as const,
    rejectionReason: null,
    proposedBy: "00000000-0000-4000-8000-000000000002",
    commodity: null,
    createdAt: "2026-12-22T02:00:00Z",
    productCount: 0,
  },
  {
    categoryId: "cat-2222-4222-8222-222222222222",
    name: "Cà phê nhân Robusta chế biến ướt",
    status: "APPROVED" as const,
    rejectionReason: null,
    proposedBy: null,
    commodity: "COFFEE" as const,
    createdAt: "2026-11-01T00:00:00Z",
    productCount: 14,
  },
  {
    categoryId: "cat-3333-4333-8333-333333333333",
    name: "Cà phê nhân xô truyền thống",
    status: "APPROVED" as const,
    rejectionReason: null,
    proposedBy: null,
    commodity: null,
    createdAt: "2026-10-15T00:00:00Z",
    productCount: 3,
  },
  {
    categoryId: "cat-4444-4444-8444-444444444444",
    name: "Tiêu đen Đắk Nông",
    status: "REJECTED" as const,
    rejectionReason: "Giai đoạn hiện tại chỉ hỗ trợ mặt hàng cà phê.",
    proposedBy: "00000000-0000-4000-8000-000000000002",
    commodity: null,
    createdAt: "2026-12-10T04:30:00Z",
    productCount: 0,
  },
  {
    categoryId: "cat-5555-4555-8555-555555555555",
    name: "Cà phê nhân vụ cũ 2024",
    status: "ARCHIVED" as const,
    rejectionReason: null,
    proposedBy: null,
    commodity: "COFFEE" as const,
    createdAt: "2025-10-01T00:00:00Z",
    productCount: 2,
  },
]

const mockStaffListings = [
  {
    listingId: "11110000-0000-4000-8000-000000000001",
    productName: "Cà phê Robusta sàng 18 Đắk Lắk",
    sellerId: "00000000-0000-4000-8000-000000000002",
    sellerOrgName: null,
    status: "AVAILABLE",
    suspended: false,
    createdAt: "2026-12-20T03:00:00Z",
  },
  {
    listingId: "11110000-0000-4000-8000-000000000002",
    productName: "Cà phê Arabica Lâm Đồng vụ 2026",
    sellerId: "00000000-0000-4000-8000-000000000003",
    sellerOrgName: null,
    status: "PARTIALLY_COMMITTED",
    suspended: true,
    createdAt: "2026-12-18T08:15:00Z",
  },
]

export const moderationHandlers = [
  http.get("*/api/v1/admin/categories", ({ request }) => {
    const url = new URL(request.url)
    const status = url.searchParams.get("status")
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase()
    const filtered = mockCategories.filter((c) => {
      if (status && c.status !== status) return false
      if (q && !c.name.toLowerCase().includes(q)) return false
      return true
    })
    return HttpResponse.json({
      content: filtered,
      page: 0,
      size: 20,
      totalElements: filtered.length,
      totalPages: filtered.length > 0 ? 1 : 0,
    })
  }),
  http.put("*/api/v1/admin/categories/:id/approve", ({ params }) => {
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[0]!
    return HttpResponse.json({
      ...found,
      status: "APPROVED",
      commodity: "COFFEE",
    })
  }),
  http.put("*/api/v1/admin/categories/:id/reject", async ({ params, request }) => {
    const body = (await request.json()) as { reason: string }
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[0]!
    return HttpResponse.json({
      ...found,
      status: "REJECTED",
      rejectionReason: body.reason,
    })
  }),
  http.put("*/api/v1/admin/categories/:id/commodity", ({ params }) => {
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[2]!
    return HttpResponse.json({ ...found, commodity: "COFFEE" })
  }),
  http.put("*/api/v1/admin/categories/:id", async ({ params, request }) => {
    const body = (await request.json()) as { name: string }
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[0]!
    return HttpResponse.json({ ...found, name: body.name })
  }),
  http.post("*/api/v1/admin/categories/:id/archive", ({ params }) => {
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[1]!
    return HttpResponse.json({ ...found, status: "ARCHIVED" })
  }),
  http.post("*/api/v1/admin/categories/:id/unarchive", ({ params }) => {
    const found =
      mockCategories.find((c) => c.categoryId === params.id) ??
      mockCategories[4]!
    return HttpResponse.json({ ...found, status: "APPROVED" })
  }),
  http.get("*/api/v1/admin/listings", ({ request }) => {
    const url = new URL(request.url)
    const status = url.searchParams.get("status")
    const suspended = url.searchParams.get("suspended")
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase()
    const filtered = mockStaffListings.filter((item) => {
      if (status && item.status !== status) return false
      if (suspended === "true" && !item.suspended) return false
      if (suspended === "false" && item.suspended) return false
      if (
        q &&
        !item.productName.toLowerCase().includes(q) &&
        !item.listingId.toLowerCase().includes(q) &&
        !item.sellerId.toLowerCase().includes(q)
      ) {
        return false
      }
      return true
    })
    return HttpResponse.json({
      content: filtered,
      page: 0,
      size: 20,
      totalElements: filtered.length,
      totalPages: filtered.length > 0 ? 1 : 0,
    })
  }),
  http.post("*/api/v1/admin/listings/:id/suspend", () => new HttpResponse(null, { status: 204 })),
  http.post("*/api/v1/admin/listings/:id/unsuspend", () => new HttpResponse(null, { status: 204 })),
]
