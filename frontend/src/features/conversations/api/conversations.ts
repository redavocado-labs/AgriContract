import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const conversationKindSchema = z.enum(["RFQ", "CONTRACT"])
export type ConversationKind = z.infer<typeof conversationKindSchema>

export const conversationStatusSchema = z.enum(["OPEN", "READ_ONLY"])
export type ConversationStatus = z.infer<typeof conversationStatusSchema>

export const messageTypeSchema = z.enum([
  "TEXT",
  "LISTING_CARD",
  "AUTO_INTRODUCTION",
  "SYSTEM",
])
export type MessageType = z.infer<typeof messageTypeSchema>

export const systemEventTypeSchema = z
  .enum([
    "RFQ_UPDATED",
    "OFFER_SENT",
    "CONTRACT_SIGNED",
    "CONTRACT_ACTIVATED",
    "OFFER_WITHDRAWN",
    "CONTRACT_TERMINATED",
    "CONTRACT_SETTLED",
    "TERMS_CHANGED",
  ])
  .nullable()
export type SystemEventType = z.infer<typeof systemEventTypeSchema>

export const conversationRfqSummarySchema = z.object({
  rfqId: z.string().min(1),
  version: z.number().int().min(1),
  coffeeType: z.enum(["ARABICA", "ROBUSTA"]),
  maxMoisturePercent: z.number().optional(),
  maxForeignMatterPercent: z.number().optional(),
  maxBlackBrokenBeansPercent: z.number().optional(),
  quantityKg: z.number(),
  priceCeiling: z.string(),
  sourceProvinceCodes: z.array(z.string()).optional().default([]),
  needByDate: z.string(),
  requireEudrPass: z.boolean().optional().default(false),
  status: z.enum(["DRAFT", "OPEN", "CLOSED"]),
  updatedAt: z.string(),
})
export type ConversationRfqSummary = z.infer<typeof conversationRfqSummarySchema>

export const conversationSchema = z.object({
  conversationId: z.string().min(1),
  buyerOrganizationId: z.string().min(1),
  buyerOrganizationName: z.string().optional(),
  sellerOrganizationId: z.string().min(1),
  sellerOrganizationName: z.string().optional(),
  kind: conversationKindSchema,
  rfqId: z.string().nullable().optional().default(null),
  rfqSummary: conversationRfqSummarySchema.nullable().optional().default(null),
  rfqUpdatedSinceLastRead: z.boolean().optional().default(false),
  contractId: z.string().nullable(),
  status: conversationStatusSchema,
  sellerVisible: z.boolean(),
  lastMessagePreview: z.string().nullable().optional().default(null),
  lastMessageAt: z.string().nullable().optional().default(null),
  unread: z.number().int().min(0),
  bindingNotice: z
    .string()
    .optional()
    .default("Chỉ điều khoản trong hợp đồng có hiệu lực"),
})
export type Conversation = z.infer<typeof conversationSchema>

export const conversationPageSchema = z.object({
  content: z.array(conversationSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type ConversationPage = z.infer<typeof conversationPageSchema>

export const conversationMessageListingSummarySchema = z.object({
  listingId: z.string().min(1),
  productName: z.string(),
  unitPrice: z.number().nullable().optional().default(null),
  coverImageFileId: z.string().nullable().optional().default(null),
  status: z.string(),
})
export type ConversationMessageListingSummary = z.infer<
  typeof conversationMessageListingSummarySchema
>

export const conversationMessageSchema = z.object({
  messageId: z.string().min(1),
  conversationId: z.string().min(1),
  sequence: z.number().int().min(1),
  type: messageTypeSchema,
  senderUserId: z.string().nullable().optional().default(null),
  senderDisplayName: z.string().nullable().optional().default(null),
  senderOrganizationId: z.string().nullable().optional().default(null),
  text: z.string().nullable().optional().default(null),
  listingId: z.string().nullable().optional().default(null),
  listingSummary: conversationMessageListingSummarySchema
    .nullable()
    .optional()
    .default(null),
  rfqVersion: z.number().int().nullable().optional().default(null),
  matchScore: z.number().nullable().optional().default(null),
  systemEvent: systemEventTypeSchema.optional().default(null),
  contractId: z.string().nullable().optional().default(null),
  contentHash: z.string().min(1),
  createdAt: z.string(),
})
export type ConversationMessage = z.infer<typeof conversationMessageSchema>

export type SendMessageInput =
  | { type: "TEXT"; text: string }
  | { type: "LISTING_CARD"; listingId: string }

export async function listMyConversations(
  params: { rfqId?: string; contractId?: string; page?: number; size?: number } = {},
  signal?: AbortSignal
): Promise<ConversationPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/conversations", {
    params: {
      ...(params.rfqId ? { rfqId: params.rfqId } : {}),
      ...(params.contractId ? { contractId: params.contractId } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
    signal,
  })
  return conversationPageSchema.parse(data)
}

export async function openRfqConversation(
  rfqId: string,
  listingId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<Conversation> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/conversations",
    { rfqId, listingId },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return conversationSchema.parse(data)
}

export async function countMyUnreadMessages(
  signal?: AbortSignal
): Promise<number> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/conversations/unread-count",
    { signal }
  )
  return z.object({ unread: z.number().int().min(0) }).parse(data).unread
}

export async function getConversation(
  conversationId: string,
  signal?: AbortSignal
): Promise<Conversation> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/conversations/${encodeURIComponent(conversationId)}`,
    { signal }
  )
  return conversationSchema.parse(data)
}

export async function listConversationMessages(
  conversationId: string,
  params: { afterSequence?: number; beforeSequence?: number; limit?: number } = {},
  signal?: AbortSignal
): Promise<ConversationMessage[]> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/conversations/${encodeURIComponent(conversationId)}/messages`,
    { params, signal }
  )
  return z.array(conversationMessageSchema).parse(data)
}

export async function sendConversationMessage(
  conversationId: string,
  input: SendMessageInput,
  idempotencyKey = newIdempotencyKey()
): Promise<ConversationMessage> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/conversations/${encodeURIComponent(conversationId)}/messages`,
    input,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return conversationMessageSchema.parse(data)
}

export async function markConversationRead(
  conversationId: string,
  lastReadSequence: number,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    `/api/v1/conversations/${encodeURIComponent(conversationId)}/read`,
    { lastReadSequence },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function readConversationForDispute(
  conversationId: string,
  reason: string,
  params: { afterSequence?: number; beforeSequence?: number; limit?: number } = {},
  signal?: AbortSignal
): Promise<ConversationMessage[]> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/admin/conversations/${encodeURIComponent(conversationId)}/messages`,
    { params: { reason, ...params }, signal }
  )
  return z.array(conversationMessageSchema).parse(data)
}
