import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const verificationStatuses = ["PENDING", "VERIFIED", "REJECTED"] as const
export type VerificationStatus = (typeof verificationStatuses)[number]

const optionalText = z
  .string()
  .nullish()
  .transform((value) => value?.trim() || null)

export const kycQueueItemSchema = z.object({
  userId: z.string().min(1),
  organizationName: optionalText,
  role: optionalText,
  verificationStatus: z.enum(verificationStatuses),
})
export type KycQueueItem = z.infer<typeof kycQueueItemSchema>

export const kycQueuePageSchema = z.object({
  content: z.array(kycQueueItemSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalPages: z.number().int().nonnegative(),
  totalElements: z.number().int().nonnegative(),
})
export type KycQueuePage = z.infer<typeof kycQueuePageSchema>

export const adminUserProfileSchema = z.object({
  userId: z.string().min(1),
  organizationName: optionalText,
  role: optionalText,
  email: optionalText,
  phone: optionalText,
  verificationStatus: z.enum(verificationStatuses),
  authorizationExpiresAt: optionalText,
  verifiedByActorId: optionalText,
  verifiedAt: optionalText,
  rejectionReason: optionalText,
})
export type AdminUserProfile = z.infer<typeof adminUserProfileSchema>

export const kycDecisionSchema = z.object({
  userId: z.string().min(1),
  verificationStatus: z.enum(verificationStatuses),
  authorizationExpiresAt: optionalText,
  verifiedByActorId: optionalText,
  verifiedAt: optionalText,
  rejectionReason: optionalText,
})
export type KycDecision = z.infer<typeof kycDecisionSchema>

export async function listKycUsers(
  verificationStatus: VerificationStatus,
  page: number,
  size = 20,
  signal?: AbortSignal
): Promise<KycQueuePage> {
  const { data } = await apiClient.get<unknown>("/api/v1/admin/users", {
    params: { verificationStatus, page, size },
    signal,
  })
  return kycQueuePageSchema.parse(data)
}

export async function getKycProfile(
  userId: string,
  signal?: AbortSignal
): Promise<AdminUserProfile> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/admin/users/${encodeURIComponent(userId)}`,
    { signal }
  )
  const parsed = adminUserProfileSchema.parse(data)
  if (parsed.userId !== userId) {
    throw new Error("Hồ sơ trả về không khớp mã người dùng đang chọn.")
  }
  return parsed
}

export async function verifyKycUser(
  userId: string,
  authorizationExpiresAt: string | null
): Promise<KycDecision> {
  // VerifyUserRequest requires the explicit authorizationExpiresAt key (ISO-8601 UTC or null).
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/users/${encodeURIComponent(userId)}/verify`,
    { authorizationExpiresAt }
  )
  return kycDecisionSchema.parse(data)
}

export const assignableRoles = [
  "BUYER",
  "SELLER",
  "INSPECTOR",
  "OPERATOR",
  "ARBITRATOR",
  "ADMIN",
] as const
export type AssignableRole = (typeof assignableRoles)[number]

export async function assignUserRole(
  userId: string,
  role: AssignableRole
): Promise<AdminUserProfile> {
  const { data } = await apiClient.put<unknown>(
    `/api/v1/admin/users/${encodeURIComponent(userId)}/role`,
    { role }
  )
  return adminUserProfileSchema.parse(data)
}

export async function rejectKycUser(
  userId: string,
  reason: string
): Promise<KycDecision> {
  const trimmed = reason.trim()
  if (!trimmed) throw new Error("Vui lòng nhập lý do từ chối hồ sơ.")
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/users/${encodeURIComponent(userId)}/reject`,
    { reason: trimmed }
  )
  return kycDecisionSchema.parse(data)
}

const kycErrorMessages: Record<string, string> = {
  USER_NOT_FOUND: "Không tìm thấy hồ sơ doanh nghiệp.",
  USER_ALREADY_VERIFIED: "Hồ sơ này đã được duyệt trước đó.",
  KYC_DOCUMENTS_MISSING:
    "Cần ít nhất một giấy phép kinh doanh đã kiểm tra xong (Sẵn sàng).",
  INVALID_VERIFICATION_TRANSITION:
    "Trạng thái hồ sơ hiện tại không cho phép thực hiện thao tác này. Vui lòng tải lại.",
  VALIDATION_FAILED: "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_ERROR: "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại.",
}

export function kycErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)
  if (Object.hasOwn(kycErrorMessages, parsed.code)) {
    return kycErrorMessages[parsed.code] ?? "Yêu cầu không thành công."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403)
    return "Chỉ tài khoản Điều phối viên mới được duyệt hoặc từ chối hồ sơ KYC."
  if (parsed.status === 404) return "Không tìm thấy hồ sơ doanh nghiệp."
  if (parsed.status === 409)
    return "Hồ sơ vừa thay đổi trạng thái. Vui lòng tải lại danh sách."
  if (parsed.status === 400)
    return parsed.message || "Dữ liệu không hợp lệ. Vui lòng kiểm tra ngày hết hạn hoặc lý do."
  if (parsed.status >= 500)
    return "Dịch vụ hồ sơ tạm thời không khả dụng. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message
}
