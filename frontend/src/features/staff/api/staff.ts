import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const accountRoles = [
  "SELLER",
  "BUYER",
  "ADMIN",
  "INSPECTOR",
  "OPERATOR",
  "ARBITRATOR",
] as const
export type AccountRole = (typeof accountRoles)[number]

export const staffFilterRoles = [
  "OPERATOR",
  "ARBITRATOR",
  "INSPECTOR",
  "ADMIN",
] as const
export type StaffFilterRole = (typeof staffFilterRoles)[number]

export const creatableStaffRoles = [
  "OPERATOR",
  "ARBITRATOR",
  "INSPECTOR",
] as const
export type CreatableStaffRole = (typeof creatableStaffRoles)[number]

export const accountVerificationStatuses = [
  "PENDING",
  "VERIFIED",
  "REJECTED",
] as const

export const accountRowSchema = z.object({
  userId: z.string().uuid(),
  organizationName: z.string(),
  role: z.enum(accountRoles),
  verificationStatus: z.enum(accountVerificationStatuses),
})
export type AccountRow = z.infer<typeof accountRowSchema>

export const accountPageSchema = z.object({
  content: z.array(accountRowSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type AccountPage = z.infer<typeof accountPageSchema>

export const staffAccountSchema = z.object({
  userId: z.string().uuid(),
  email: z.string().email(),
  displayName: z.string(),
  role: z.enum(staffFilterRoles),
  enabled: z.boolean(),
  authorizationExpiresAt: z
    .string()
    .nullable()
    .optional()
    .transform((value) => value ?? null),
  createdAt: z.string(),
  lockedAt: z
    .string()
    .nullable()
    .optional()
    .transform((value) => value ?? null),
})
export type StaffAccount = z.infer<typeof staffAccountSchema>

export interface SearchAccountsParams {
  role?: AccountRole
  q?: string
  page?: number
  size?: number
}

export interface CreateStaffAccountRequest {
  email: string
  displayName: string
  role: CreatableStaffRole
}

export interface StaffLockRequest {
  reason: string
}

export interface InspectorLicenceRequest {
  authorizationExpiresAt: string | null
  reason?: string | null
}

export async function searchAccounts(
  params: SearchAccountsParams,
  signal?: AbortSignal
): Promise<AccountPage> {
  const trimmedQ = params.q?.trim()
  const { data } = await apiClient.get<unknown>("/api/v1/admin/accounts", {
    params: {
      ...(params.role ? { role: params.role } : {}),
      ...(trimmedQ && trimmedQ.length >= 2 ? { q: trimmedQ } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
    signal,
  })
  return accountPageSchema.parse(data)
}

export async function createStaffAccount(
  body: CreateStaffAccountRequest,
  idempotencyKey: string = newIdempotencyKey()
): Promise<StaffAccount> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/admin/staff",
    {
      email: body.email.trim(),
      displayName: body.displayName.trim(),
      role: body.role,
    },
    {
      headers: { "Idempotency-Key": idempotencyKey },
    }
  )
  return staffAccountSchema.parse(data)
}

export async function lockStaffAccount(
  userId: string,
  body: StaffLockRequest,
  idempotencyKey: string = newIdempotencyKey()
): Promise<StaffAccount> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/staff/${encodeURIComponent(userId)}/lock`,
    { reason: body.reason.trim() },
    {
      headers: { "Idempotency-Key": idempotencyKey },
    }
  )
  return staffAccountSchema.parse(data)
}

export async function unlockStaffAccount(
  userId: string,
  body: StaffLockRequest,
  idempotencyKey: string = newIdempotencyKey()
): Promise<StaffAccount> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/staff/${encodeURIComponent(userId)}/unlock`,
    { reason: body.reason.trim() },
    {
      headers: { "Idempotency-Key": idempotencyKey },
    }
  )
  return staffAccountSchema.parse(data)
}

export async function setInspectorLicence(
  userId: string,
  body: InspectorLicenceRequest,
  idempotencyKey: string = newIdempotencyKey()
): Promise<StaffAccount> {
  const trimmedReason = body.reason?.trim()
  const payload: { authorizationExpiresAt: string | null; reason?: string } = {
    authorizationExpiresAt: body.authorizationExpiresAt,
  }
  if (trimmedReason) {
    payload.reason = trimmedReason
  }
  const { data } = await apiClient.put<unknown>(
    `/api/v1/admin/staff/${encodeURIComponent(userId)}/inspector-licence`,
    payload,
    {
      headers: { "Idempotency-Key": idempotencyKey },
    }
  )
  return staffAccountSchema.parse(data)
}
