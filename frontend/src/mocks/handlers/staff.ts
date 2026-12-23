import { http, HttpResponse } from "msw"
import type {
  AccountRow,
  CreateStaffAccountRequest,
  InspectorLicenceRequest,
  StaffAccount,
  StaffFilterRole,
} from "@/features/staff"
import { ARBITRATOR_ID, OPERATOR_ID } from "../fixtures/bf04"

export const ADMIN_SELF_ID = "ad000000-0000-4000-8000-000000000001"
export const ADMIN_OTHER_ID = "ad000000-0000-4000-8000-000000000002"
export const OPERATOR_2_ID = "0be7a700-0000-4000-8000-00000000d002"
export const INSPECTOR_1_ID = "1e000000-0000-4000-8000-000000000001"
export const INSPECTOR_2_ID = "1e000000-0000-4000-8000-000000000002"

interface StoredStaff extends StaffAccount {
  verificationStatus: "PENDING" | "VERIFIED" | "REJECTED"
}

function initialStaff(): StoredStaff[] {
  return [
    {
      userId: OPERATOR_ID,
      email: "vanhanh1@agricontract.vn",
      displayName: "Nguyễn Thị Hồng Nhung",
      role: "OPERATOR",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-10-01T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: OPERATOR_2_ID,
      email: "vanhanh2@agricontract.vn",
      displayName: "Trần Quốc Bảo",
      role: "OPERATOR",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-10-12T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: ARBITRATOR_ID,
      email: "trongtai1@agricontract.vn",
      displayName: "Lê Minh Quân",
      role: "ARBITRATOR",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-09-15T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: INSPECTOR_1_ID,
      email: "giamdinh1@agricontract.vn",
      displayName: "Phạm Văn Hùng",
      role: "INSPECTOR",
      enabled: true,
      authorizationExpiresAt: "2027-06-30T16:59:59Z",
      createdAt: "2026-11-01T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: INSPECTOR_2_ID,
      email: "giamdinh2@agricontract.vn",
      displayName: "H’Hen Niê",
      role: "INSPECTOR",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-12-10T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: ADMIN_SELF_ID,
      email: "admin1@agricontract.vn",
      displayName: "Quản trị viên Chính",
      role: "ADMIN",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-09-01T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
    {
      userId: ADMIN_OTHER_ID,
      email: "admin2@agricontract.vn",
      displayName: "Đặng Hoàng Nam",
      role: "ADMIN",
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: "2026-09-05T08:00:00Z",
      lockedAt: null,
      verificationStatus: "VERIFIED",
    },
  ]
}

let staffStore: StoredStaff[] = initialStaff()

export function resetStaffMocks() {
  staffStore = initialStaff()
}

function toAccountRow(staff: StoredStaff): AccountRow {
  return {
    userId: staff.userId,
    organizationName: staff.displayName,
    role: staff.role,
    verificationStatus: staff.verificationStatus,
  }
}

function toStaffAccount(staff: StoredStaff): StaffAccount {
  return {
    userId: staff.userId,
    email: staff.email,
    displayName: staff.displayName,
    role: staff.role,
    enabled: staff.enabled,
    authorizationExpiresAt: staff.authorizationExpiresAt,
    createdAt: staff.createdAt,
    lockedAt: staff.lockedAt,
  }
}

export const staffHandlers = [
  http.get("*/api/v1/admin/accounts", ({ request }) => {
    const url = new URL(request.url)
    const role = url.searchParams.get("role") as StaffFilterRole | null
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase()
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )

    let filtered = staffStore
    if (role) {
      filtered = filtered.filter((item) => item.role === role)
    }
    if (q) {
      filtered = filtered.filter((item) =>
        item.displayName.toLowerCase().includes(q)
      )
    }

    const start = page * size
    const content = filtered.slice(start, start + size).map(toAccountRow)
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    })
  }),

  http.post("*/api/v1/admin/staff", async ({ request }) => {
    const body = (await request.json()) as CreateStaffAccountRequest
    const normalizedEmail = body.email.trim().toLowerCase()
    if (staffStore.some((item) => item.email.toLowerCase() === normalizedEmail)) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 409,
          error: "Conflict",
          code: "EMAIL_ALREADY_CLAIMED",
          message: "Email already used",
          path: "/api/v1/admin/staff",
          traceId: "bf04-staff-dup",
        },
        { status: 409 }
      )
    }
    const created: StoredStaff = {
      userId: crypto.randomUUID(),
      email: body.email.trim(),
      displayName: body.displayName.trim(),
      role: body.role,
      enabled: true,
      authorizationExpiresAt: null,
      createdAt: new Date().toISOString(),
      lockedAt: null,
      verificationStatus: "VERIFIED",
    }
    staffStore = [created, ...staffStore]
    return HttpResponse.json(toStaffAccount(created), { status: 201 })
  }),

  http.post("*/api/v1/admin/staff/:userId/lock", ({ params }) => {
    const userId = String(params.userId)
    const target = staffStore.find((item) => item.userId === userId)
    if (!target) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "USER_NOT_FOUND",
          message: "Not found",
          path: `/api/v1/admin/staff/${userId}/lock`,
          traceId: "bf04-staff-404",
        },
        { status: 404 }
      )
    }
    target.enabled = false
    target.lockedAt = new Date().toISOString()
    return HttpResponse.json(toStaffAccount(target))
  }),

  http.post("*/api/v1/admin/staff/:userId/unlock", ({ params }) => {
    const userId = String(params.userId)
    const target = staffStore.find((item) => item.userId === userId)
    if (!target) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "USER_NOT_FOUND",
          message: "Not found",
          path: `/api/v1/admin/staff/${userId}/unlock`,
          traceId: "bf04-staff-404",
        },
        { status: 404 }
      )
    }
    target.enabled = true
    target.lockedAt = null
    return HttpResponse.json(toStaffAccount(target))
  }),

  http.put(
    "*/api/v1/admin/staff/:userId/inspector-licence",
    async ({ params, request }) => {
      const userId = String(params.userId)
      const target = staffStore.find((item) => item.userId === userId)
      if (!target) {
        return HttpResponse.json(
          {
            timestamp: new Date().toISOString(),
            status: 404,
            error: "Not Found",
            code: "USER_NOT_FOUND",
            message: "Not found",
            path: `/api/v1/admin/staff/${userId}/inspector-licence`,
            traceId: "bf04-licence-404",
          },
          { status: 404 }
        )
      }
      const body = (await request.json()) as InspectorLicenceRequest
      target.authorizationExpiresAt = body.authorizationExpiresAt ?? null
      return HttpResponse.json(toStaffAccount(target))
    }
  ),
]
