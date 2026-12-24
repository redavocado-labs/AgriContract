import { z } from "zod"
import { apiClient } from "@/shared/api/client"

const moneyStringSchema = z.string().regex(/^[0-9]+\.[0-9]{2}$/)

export const failedMoneyLegKinds = [
  "DEPOSIT_LOCK",
  "REMEDY_LEG",
  "SETTLEMENT_LEG",
] as const
export type FailedMoneyLegKind = (typeof failedMoneyLegKinds)[number]

export const failedMoneyLegSchema = z.object({
  kind: z.enum(failedMoneyLegKinds),
  contractId: z.string().uuid(),
  milestoneId: z.string().uuid().nullable(),
  amount: moneyStringSchema,
  failureReason: z.string().nullable(),
  failedAttempts: z.number().int().nonnegative(),
  nextAttemptAt: z.string().nullable(),
  buyerOrgName: z.string().nullable(),
  sellerOrgName: z.string().nullable(),
})
export type FailedMoneyLeg = z.infer<typeof failedMoneyLegSchema>

export const failedMoneyLegPageSchema = z.object({
  content: z.array(failedMoneyLegSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type FailedMoneyLegPage = z.infer<typeof failedMoneyLegPageSchema>

export interface ListFailedMoneyLegsParams {
  kind?: FailedMoneyLegKind
  page?: number
  size?: number
}

export async function listFailedMoneyLegs(
  params: ListFailedMoneyLegsParams = {},
  signal?: AbortSignal
): Promise<FailedMoneyLegPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/escrows/failed-legs", {
    params: {
      ...(params.kind ? { kind: params.kind } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
    signal,
  })
  return failedMoneyLegPageSchema.parse(data)
}
