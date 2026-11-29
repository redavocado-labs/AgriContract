import type { AppRole } from "@/shared/auth/auth-store"
import type { AdminUserProfile, VerificationStatus } from "@/features/kyc"
import { BUYER_ID, OPERATOR_ID, SELLER_ID } from "./bf04-fixtures"

const kycProfiles: AdminUserProfile[] = [
  {
    userId: "55000000-0000-4000-8000-000000000001",
    organizationName: "HTX Cà phê Cư M'gar",
    role: "SELLER",
    email: "cumgar.htx@example.test",
    phone: "0912345678",
    verificationStatus: "PENDING",
    authorizationExpiresAt: null,
    verifiedByActorId: null,
    verifiedAt: null,
    rejectionReason: null,
  },
  {
    userId: "55000000-0000-4000-8000-000000000002",
    organizationName: "Công ty TNHH Rang Xay Cao Nguyên",
    role: "BUYER",
    email: "thu mua@caonguyen.example.test".replace(" ", ""),
    phone: "0987654321",
    verificationStatus: "PENDING",
    authorizationExpiresAt: null,
    verifiedByActorId: null,
    verifiedAt: null,
    rejectionReason: null,
  },
  {
    userId: SELLER_ID,
    organizationName: "HTX Nông nghiệp Ea Kar",
    role: "SELLER",
    email: "seller@example.test",
    phone: "0901112233",
    verificationStatus: "VERIFIED",
    authorizationExpiresAt: "2027-12-31T16:59:59.000Z",
    verifiedByActorId: OPERATOR_ID,
    verifiedAt: "2026-11-20T03:00:00.000Z",
    rejectionReason: null,
  },
  {
    userId: BUYER_ID,
    organizationName: "Công ty TNHH Cà phê Tây Nguyên",
    role: "BUYER",
    email: "buyer@example.test",
    phone: "0904445566",
    verificationStatus: "VERIFIED",
    authorizationExpiresAt: null,
    verifiedByActorId: OPERATOR_ID,
    verifiedAt: "2026-11-20T02:30:00.000Z",
    rejectionReason: null,
  },
  {
    userId: "55000000-0000-4000-8000-000000000003",
    organizationName: "Doanh nghiệp Tư nhân Đắk Mil",
    role: "SELLER",
    email: "dakmil@example.test",
    phone: "0933221100",
    verificationStatus: "REJECTED",
    authorizationExpiresAt: null,
    verifiedByActorId: OPERATOR_ID,
    verifiedAt: "2026-11-21T04:15:00.000Z",
    rejectionReason: "Giấy ủy quyền người đại diện đã hết hạn.",
  },
]

export function handleKycMock(
  method: string,
  path: string,
  params: Record<string, unknown>,
  body: unknown,
  viewer: AppRole
): { status: number; data?: unknown } | null {
  if (!path.startsWith("/api/v1/admin/users")) return null
  if (viewer !== "OPERATOR") {
    return {
      status: 403,
      data: {
        timestamp: new Date().toISOString(),
        status: 403,
        error: "Forbidden",
        code: "FORBIDDEN",
        message: "Only OPERATOR can access KYC review endpoints.",
        path,
        traceId: "mock-trace",
      },
    }
  }

  if (method === "get" && path === "/api/v1/admin/users") {
    const status = (params.verificationStatus ?? "PENDING") as VerificationStatus
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    const filtered = kycProfiles.filter((item) => item.verificationStatus === status)
    const slice = filtered.slice(page * size, (page + 1) * size).map((item) => ({
      userId: item.userId,
      organizationName: item.organizationName,
      role: item.role,
      verificationStatus: item.verificationStatus,
    }))
    return {
      status: 200,
      data: {
        content: slice,
        page,
        size,
        totalElements: filtered.length,
        totalPages: Math.max(1, Math.ceil(filtered.length / size)),
      },
    }
  }

  const detailMatch = path.match(/^\/api\/v1\/admin\/users\/([^/]+)$/)
  if (method === "get" && detailMatch) {
    const profile = kycProfiles.find((item) => item.userId === detailMatch[1])
    if (!profile) {
      return {
        status: 404,
        data: {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "USER_NOT_FOUND",
          message: "User not found",
          path,
          traceId: "mock-trace",
        },
      }
    }
    return { status: 200, data: profile }
  }

  const verifyMatch = path.match(/^\/api\/v1\/admin\/users\/([^/]+)\/verify$/)
  if (method === "post" && verifyMatch) {
    const profile = kycProfiles.find((item) => item.userId === verifyMatch[1])
    if (!profile) return { status: 404, data: { code: "USER_NOT_FOUND", status: 404 } }
    if (profile.verificationStatus !== "PENDING") {
      return {
        status: 409,
        data: {
          timestamp: new Date().toISOString(),
          status: 409,
          error: "Conflict",
          code: "INVALID_VERIFICATION_TRANSITION",
          message: "Profile is not PENDING",
          path,
          traceId: "mock-trace",
        },
      }
    }
    const payload = (body ?? {}) as { authorizationExpiresAt?: string | null }
    const now = new Date().toISOString()
    profile.verificationStatus = "VERIFIED"
    profile.authorizationExpiresAt = payload.authorizationExpiresAt ?? null
    profile.verifiedByActorId = OPERATOR_ID
    profile.verifiedAt = now
    profile.rejectionReason = null
    return {
      status: 200,
      data: {
        userId: profile.userId,
        verificationStatus: profile.verificationStatus,
        authorizationExpiresAt: profile.authorizationExpiresAt,
        verifiedByActorId: profile.verifiedByActorId,
        verifiedAt: profile.verifiedAt,
        rejectionReason: null,
      },
    }
  }

  const rejectMatch = path.match(/^\/api\/v1\/admin\/users\/([^/]+)\/reject$/)
  if (method === "post" && rejectMatch) {
    const profile = kycProfiles.find((item) => item.userId === rejectMatch[1])
    if (!profile) return { status: 404, data: { code: "USER_NOT_FOUND", status: 404 } }
    if (profile.verificationStatus !== "PENDING") {
      return {
        status: 409,
        data: {
          timestamp: new Date().toISOString(),
          status: 409,
          error: "Conflict",
          code: "INVALID_VERIFICATION_TRANSITION",
          message: "Profile is not PENDING",
          path,
          traceId: "mock-trace",
        },
      }
    }
    const payload = (body ?? {}) as { reason?: string }
    const reason = payload.reason?.trim()
    if (!reason) {
      return {
        status: 400,
        data: {
          timestamp: new Date().toISOString(),
          status: 400,
          error: "Bad Request",
          code: "VALIDATION_FAILED",
          message: "reason is required",
          path,
          traceId: "mock-trace",
        },
      }
    }
    const now = new Date().toISOString()
    profile.verificationStatus = "REJECTED"
    profile.verifiedByActorId = OPERATOR_ID
    profile.verifiedAt = now
    profile.rejectionReason = reason
    return {
      status: 200,
      data: {
        userId: profile.userId,
        verificationStatus: profile.verificationStatus,
        authorizationExpiresAt: null,
        verifiedByActorId: profile.verifiedByActorId,
        verifiedAt: profile.verifiedAt,
        rejectionReason: profile.rejectionReason,
      },
    }
  }

  return null
}
