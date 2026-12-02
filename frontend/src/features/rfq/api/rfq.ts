import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const coffeeTypeSchema = z.enum(["ARABICA", "ROBUSTA"])
export type CoffeeType = z.infer<typeof coffeeTypeSchema>

export const rfqStatusSchema = z.enum(["DRAFT", "OPEN", "CLOSED"])
export type RfqStatus = z.infer<typeof rfqStatusSchema>

export const rfqCloseReasonSchema = z.enum(["BUYER_CLOSED", "EXPIRED"]).nullable()
export type RfqCloseReason = z.infer<typeof rfqCloseReasonSchema>

export const eudrStatusSchema = z.enum(["PASS", "NOT_PASS", "INCONCLUSIVE", "PENDING"])
export type EudrStatus = z.infer<typeof eudrStatusSchema>

export const rfqInputSchema = z.object({
  coffeeType: coffeeTypeSchema,
  maxMoisturePercent: z.number().gt(0).max(100),
  maxForeignMatterPercent: z.number().gt(0).max(100),
  maxBlackBrokenBeansPercent: z.number().gt(0).max(100),
  quantityKg: z.number().gt(0),
  priceCeiling: z.string().regex(/^[0-9]+\.[0-9]{2}$/),
  sourceProvinceCodes: z.array(z.string()).max(34).optional().default([]),
  needByDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  requireEudrPass: z.boolean().optional().default(false),
  expiresAt: z.string().nullable().optional(),
  note: z.string().max(2000).nullable().optional(),
})
export type RfqInput = z.input<typeof rfqInputSchema>

export const rfqResponseSchema = rfqInputSchema.extend({
  rfqId: z.string().min(1),
  buyerOrganizationId: z.string().min(1),
  createdByUserId: z.string().optional(),
  status: rfqStatusSchema,
  closeReason: rfqCloseReasonSchema.optional().default(null),
  version: z.number().int().min(1),
  offeredQuantityKg: z.number().min(0),
  signedQuantityKg: z.number().min(0),
  overOffered: z.boolean().optional().default(false),
  autoIntroductionEnabled: z.boolean().optional().default(false),
  copiedFromRfqId: z.string().nullable().optional().default(null),
  createdAt: z.string(),
  publishedAt: z.string().nullable().optional().default(null),
  updatedAt: z.string().nullable().optional().default(null),
  closedAt: z.string().nullable().optional().default(null),
})
export type RfqResponse = z.infer<typeof rfqResponseSchema>

export const rfqPageSchema = z.object({
  content: z.array(rfqResponseSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type RfqPage = z.infer<typeof rfqPageSchema>

export const rfqMatchCriterionSchema = z.object({
  criterion: z.enum([
    "QUALITY",
    "PRICE",
    "AVAILABILITY_DATE",
    "PROVINCE",
    "QUANTITY",
  ]),
  maxPoints: z.number(),
  points: z.number().min(0),
  detail: z.string().optional(),
})
export type RfqMatchCriterion = z.infer<typeof rfqMatchCriterionSchema>

export const rfqMatchItemSchema = z.object({
  listingId: z.string().min(1),
  listingVersionToken: z.string().min(1),
  sellerOrganizationId: z.string().min(1),
  sellerOrganizationName: z.string().optional(),
  listing: z.object({
    productName: z.string(),
    coffeeType: coffeeTypeSchema,
    coverImageUrl: z.string().nullable().optional(),
    askingUnitPrice: z.string().regex(/^[0-9]+\.[0-9]{2}$/),
    quantityAvailable: z.number().min(0),
    minOrderQuantity: z.number().gt(0),
    estimatedAvailabilityDate: z.string().nullable().optional(),
    plotProvinceCodes: z.array(z.string()),
    eudrStatus: eudrStatusSchema,
  }),
  sellerReputation: z
    .object({
      score: z.number().int().min(0).max(100).nullable(),
      locked: z.boolean(),
    })
    .nullable()
    .optional(),
  score: z.string(),
  displayScore: z.number().min(0).max(100),
  criteria: z.array(rfqMatchCriterionSchema).length(5),
  rfqVersion: z.number().int().min(1),
  introducedAutomatically: z.boolean().optional().default(false),
  conversationId: z.string().nullable().optional().default(null),
})
export type RfqMatchItem = z.infer<typeof rfqMatchItemSchema>

export const rfqMatchPageSchema = z.object({
  content: z.array(rfqMatchItemSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type RfqMatchPage = z.infer<typeof rfqMatchPageSchema>

export async function listMyRfqs(
  params: { status?: RfqStatus; page?: number; size?: number } = {},
  signal?: AbortSignal
): Promise<RfqPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/rfqs", {
    params: {
      ...(params.status ? { status: params.status } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
    signal,
  })
  return rfqPageSchema.parse(data)
}

export async function getRfq(
  rfqId: string,
  signal?: AbortSignal
): Promise<RfqResponse> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}`,
    { signal }
  )
  return rfqResponseSchema.parse(data)
}

export async function createRfq(
  input: RfqInput,
  idempotencyKey = newIdempotencyKey()
): Promise<RfqResponse> {
  const { data } = await apiClient.post<unknown>("/api/v1/rfqs", input, {
    headers: { "Idempotency-Key": idempotencyKey },
  })
  return rfqResponseSchema.parse(data)
}

export async function updateRfq(
  rfqId: string,
  input: RfqInput,
  idempotencyKey = newIdempotencyKey()
): Promise<RfqResponse> {
  const { data } = await apiClient.put<unknown>(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}`,
    input,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return rfqResponseSchema.parse(data)
}

export async function publishRfq(
  rfqId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<RfqResponse> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}/publish`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return rfqResponseSchema.parse(data)
}

export async function closeRfq(
  rfqId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}/close`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function copyRfq(
  rfqId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<RfqResponse> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}/copy`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return rfqResponseSchema.parse(data)
}

export async function listRfqMatches(
  rfqId: string,
  params: { page?: number; size?: number } = {},
  signal?: AbortSignal
): Promise<RfqMatchPage> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/rfqs/${encodeURIComponent(rfqId)}/matches`,
    {
      params: { page: params.page ?? 0, size: params.size ?? 20 },
      signal,
    }
  )
  return rfqMatchPageSchema.parse(data)
}
