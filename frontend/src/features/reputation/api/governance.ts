import { z } from "zod"
import { apiClient } from "@/shared/api/client"

export const reputationActionTypeEnum = z.enum([
  "UNLOCK_EARLY",
  "CLEAR_ELEVATED_RISK",
])
export type ReputationActionType = z.infer<typeof reputationActionTypeEnum>

export const reputationActionStatusEnum = z.enum([
  "PROPOSED",
  "APPROVED",
  "REJECTED",
])
export type ReputationActionStatus = z.infer<typeof reputationActionStatusEnum>

export const reputationActionSchema = z.object({
  actionId: z.string().min(1),
  actionType: reputationActionTypeEnum,
  lockEntryId: z.string().nullable(),
  targetUserId: z.string().nullable(),
  buyerId: z.string().nullable(),
  sellerId: z.string().nullable(),
  reason: z.string(),
  proposedBy: z.string().min(1),
  proposedAt: z.string().min(1),
  status: reputationActionStatusEnum,
  decidedBy: z.string().nullable(),
  decidedAt: z.string().nullable(),
  decisionNote: z.string().nullable(),
})
export type ReputationAction = z.infer<typeof reputationActionSchema>

export const reputationActionPageSchema = z.object({
  content: z.array(reputationActionSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
})
export type ReputationActionPage = z.infer<typeof reputationActionPageSchema>

export const reputationActiveLockSchema = z.object({
  lockEntryId: z.string().min(1),
  userId: z.string().min(1),
  penalizedRole: z.enum(["BUYER", "SELLER"]),
  lockedAt: z.string().min(1),
  lockedUntil: z.string().min(1),
  remedyDecisionId: z.string().nullable(),
  pendingActionId: z.string().nullable(),
})
export type ReputationActiveLock = z.infer<typeof reputationActiveLockSchema>

export const reputationActiveLockPageSchema = z.object({
  content: z.array(reputationActiveLockSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
})
export type ReputationActiveLockPage = z.infer<
  typeof reputationActiveLockPageSchema
>

export const elevatedRiskPairSchema = z.object({
  buyerId: z.string().min(1),
  sellerId: z.string().min(1),
  firstDetectedAt: z.string().min(1),
  lastDetectedAt: z.string().min(1),
  reviewDueAt: z.string().min(1),
  contractCount: z.number().int().min(1),
  pendingActionId: z.string().nullable(),
})
export type ElevatedRiskPair = z.infer<typeof elevatedRiskPairSchema>

export const elevatedRiskPairPageSchema = z.object({
  content: z.array(elevatedRiskPairSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
})
export type ElevatedRiskPairPage = z.infer<typeof elevatedRiskPairPageSchema>

export type ProposeReputationActionInput =
  | {
      actionType: "UNLOCK_EARLY"
      lockEntryId: string
      reason: string
    }
  | {
      actionType: "CLEAR_ELEVATED_RISK"
      buyerId: string
      sellerId: string
      reason: string
    }

export async function listActiveReputationLocks(
  params: { userId?: string; page?: number; size?: number },
  signal?: AbortSignal
): Promise<ReputationActiveLockPage> {
  const trimmedUserId = params.userId?.trim()
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/reputation/locks",
    {
      params: {
        ...(trimmedUserId ? { userId: trimmedUserId } : {}),
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
      signal,
    }
  )
  return reputationActiveLockPageSchema.parse(data)
}

export async function listElevatedRiskPairs(
  params: { page?: number; size?: number },
  signal?: AbortSignal
): Promise<ElevatedRiskPairPage> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/reputation/elevated-risk-pairs",
    {
      params: {
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
      signal,
    }
  )
  return elevatedRiskPairPageSchema.parse(data)
}

export async function listReputationActions(
  params: {
    status?: ReputationActionStatus
    mine?: boolean
    page?: number
    size?: number
  },
  signal?: AbortSignal
): Promise<ReputationActionPage> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/reputation/actions",
    {
      params: {
        ...(params.status ? { status: params.status } : {}),
        ...(params.mine !== undefined ? { mine: params.mine } : {}),
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
      signal,
    }
  )
  return reputationActionPageSchema.parse(data)
}

export async function proposeReputationAction(
  input: ProposeReputationActionInput,
  idempotencyKey: string
): Promise<ReputationAction> {
  const payload =
    input.actionType === "UNLOCK_EARLY"
      ? {
          actionType: "UNLOCK_EARLY" as const,
          lockEntryId: input.lockEntryId,
          reason: input.reason.trim(),
        }
      : {
          actionType: "CLEAR_ELEVATED_RISK" as const,
          buyerId: input.buyerId,
          sellerId: input.sellerId,
          reason: input.reason.trim(),
        }
  const { data } = await apiClient.post<unknown>(
    "/api/v1/admin/reputation/actions/propose",
    payload,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return reputationActionSchema.parse(data)
}

export async function approveReputationAction(
  actionId: string,
  note: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/reputation/actions/${encodeURIComponent(actionId)}/approve`,
    { note: note.trim() },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function rejectReputationAction(
  actionId: string,
  note: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/reputation/actions/${encodeURIComponent(actionId)}/reject`,
    { note: note.trim() },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}
