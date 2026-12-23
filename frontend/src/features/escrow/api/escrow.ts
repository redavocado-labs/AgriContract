import { z } from "zod"
import { apiClient } from "@/shared/api/client"

const moneyStringSchema = z.string().regex(/^[0-9]+\.[0-9]{2}$/)

export const escrowDirections = ["LOCKED", "IN", "OUT"] as const
export type EscrowDirection = (typeof escrowDirections)[number]

export const escrowFundTypes = [
  "BUYER_DEPOSIT",
  "SELLER_DEPOSIT",
  "MILESTONE_PAYMENT",
] as const
export type EscrowFundType = (typeof escrowFundTypes)[number]

export const escrowPositionStatuses = [
  "NOT_REQUESTED",
  "LOCK_PENDING",
  "LOCKED",
  "LOCK_FAILED",
  "PAYOUT_PENDING",
  "CLOSED",
] as const
export type EscrowPositionStatus = (typeof escrowPositionStatuses)[number]

export const nextPayoutSchema = z.object({
  contractId: z.string().uuid(),
  milestoneId: z.string().uuid(),
  amount: moneyStringSchema,
  expectedAt: z.string().nullable(),
})
export type NextPayout = z.infer<typeof nextPayoutSchema>

export const escrowSummarySchema = z.object({
  locked: moneyStringSchema,
  releasedThisMonth: moneyStringSchema,
  receivedThisMonth: moneyStringSchema,
  nextPayouts: z.array(nextPayoutSchema).max(5),
})
export type EscrowSummary = z.infer<typeof escrowSummarySchema>

export const escrowEntrySchema = z.object({
  entryId: z.string().uuid(),
  createdAt: z.string(),
  contractId: z.string().uuid(),
  milestoneId: z.string().uuid().nullable(),
  productName: z.string().nullable(),
  entryType: z.string().min(1),
  fundType: z.enum(escrowFundTypes),
  direction: z.enum(escrowDirections),
  amount: moneyStringSchema,
})
export type EscrowEntry = z.infer<typeof escrowEntrySchema>

export const escrowEntryPageSchema = z.object({
  content: z.array(escrowEntrySchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type EscrowEntryPage = z.infer<typeof escrowEntryPageSchema>

export const contractDepositPositionSchema = z.object({
  role: z.enum(["BUYER", "SELLER"]),
  amount: moneyStringSchema,
  status: z.enum(escrowPositionStatuses),
  failureReason: z.string().nullable().optional(),
})
export type ContractDepositPosition = z.infer<
  typeof contractDepositPositionSchema
>

export const contractMilestonePositionSchema = z.object({
  milestoneId: z.string().uuid(),
  milestoneIndex: z.number().int().positive(),
  amount: moneyStringSchema,
  status: z.enum(escrowPositionStatuses),
  lockedAt: z.string().nullable(),
  settledAt: z.string().nullable(),
  failureReason: z.string().nullable().optional(),
})
export type ContractMilestonePosition = z.infer<
  typeof contractMilestonePositionSchema
>

export const contractEscrowSchema = z.object({
  contractId: z.string().uuid(),
  totals: z.object({
    locked: moneyStringSchema,
    released: moneyStringSchema,
    refunded: moneyStringSchema,
  }),
  deposits: z.array(contractDepositPositionSchema).max(2),
  milestones: z.array(contractMilestonePositionSchema),
})
export type ContractEscrow = z.infer<typeof contractEscrowSchema>

export interface ListMyEscrowEntriesParams {
  contractId?: string
  direction?: EscrowDirection
  from?: string
  to?: string
  page?: number
  size?: number
}

export async function getMyEscrowSummary(
  signal?: AbortSignal
): Promise<EscrowSummary> {
  const { data } = await apiClient.get<unknown>("/api/v1/escrows/summary", {
    signal,
  })
  return escrowSummarySchema.parse(data)
}

export async function listMyEscrowEntries(
  params: ListMyEscrowEntriesParams = {},
  signal?: AbortSignal
): Promise<EscrowEntryPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/escrows/entries", {
    params: {
      ...(params.contractId ? { contractId: params.contractId } : {}),
      ...(params.direction ? { direction: params.direction } : {}),
      ...(params.from ? { from: params.from } : {}),
      ...(params.to ? { to: params.to } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
    signal,
  })
  return escrowEntryPageSchema.parse(data)
}

export async function getContractEscrow(
  contractId: string,
  signal?: AbortSignal
): Promise<ContractEscrow> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/escrows/contracts/${encodeURIComponent(contractId)}`,
    { signal }
  )
  return contractEscrowSchema.parse(data)
}
