import axios from "axios"
import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

const publicConsentClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  timeout: 15_000,
  allowAbsoluteUrls: false,
})

export const consentCodeSchema = z.enum([
  "TERMS_OF_USE",
  "TAX_LOOKUP",
  "RFQ_AUTO_INTRODUCTION",
  "LISTING_AUTO_INTRODUCTION",
  "SHARE_ORIGINAL_DOCUMENTS",
])
export type ConsentCode = z.infer<typeof consentCodeSchema>

export const consentScopeTypeSchema = z.enum([
  "PLATFORM",
  "ORGANIZATION_APPLICATION",
  "RFQ",
  "LISTING",
  "CONTRACT",
])
export type ConsentScopeType = z.infer<typeof consentScopeTypeSchema>

export const consentStatementSchema = z.object({
  code: consentCodeSchema,
  scopeType: consentScopeTypeSchema,
  statementVersion: z.string(),
  statementHash: z.string().regex(/^[0-9a-f]{64}$/),
  text: z.string(),
  documentUrl: z.string().nullable().optional(),
})
export type ConsentStatement = z.infer<typeof consentStatementSchema>

export const consentStateSchema = z.object({
  code: consentCodeSchema,
  scopeType: consentScopeTypeSchema,
  scopeId: z.string(),
  granted: z.boolean(),
  consentRecordId: z.string().uuid().nullable().optional(),
  statementVersion: z.string().nullable().optional(),
  organizationId: z.string().uuid().nullable().optional(),
  changedAt: z.string().nullable().optional(),
  changedByUserId: z.string().uuid().nullable().optional(),
})
export type ConsentState = z.infer<typeof consentStateSchema>

export const consentRecordSchema = z.object({
  consentRecordId: z.string().uuid(),
  code: consentCodeSchema,
  scopeType: consentScopeTypeSchema,
  scopeId: z.string(),
  action: z.enum(["GRANTED", "WITHDRAWN"]),
  statementVersion: z.string(),
  statementHash: z.string(),
  actorUserId: z.string().uuid(),
  organizationId: z.string().uuid().nullable().optional(),
  recordedAt: z.string(),
})
export type ConsentRecord = z.infer<typeof consentRecordSchema>

export const consentRecordPageSchema = z.object({
  content: z.array(consentRecordSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
})
export type ConsentRecordPage = z.infer<typeof consentRecordPageSchema>

export interface ConsentChangeRequest {
  code: ConsentCode
  scopeType: ConsentScopeType
  scopeId: string
  granted: boolean
  statementVersion: string
  presentedStatementHash: string
}

export const actionConsentStatementSchema = z.object({
  code: z.string(),
  actionType: z.string(),
  role: z.enum(["BUYER", "SELLER", "ARBITRATOR"]),
  statementVersion: z.string(),
  text: z.string(),
  templateHash: z.string().regex(/^[0-9a-f]{64}$/),
})
export type ActionConsentStatement = z.infer<
  typeof actionConsentStatementSchema
>

export async function getConsentStatement(
  code: ConsentCode,
  signal?: AbortSignal
): Promise<ConsentStatement> {
  const response = await publicConsentClient.get(
    `/api/v1/consents/statements/${encodeURIComponent(code)}`,
    { signal }
  )
  return consentStatementSchema.parse(response.data)
}

export async function listMyConsents(
  params?: { code?: ConsentCode; scopeId?: string },
  signal?: AbortSignal
): Promise<ConsentState[]> {
  const response = await apiClient.get("/api/v1/consents", {
    params,
    signal,
  })
  return z.array(consentStateSchema).parse(response.data)
}

export async function setConsent(
  body: ConsentChangeRequest,
  idempotencyKey = newIdempotencyKey()
): Promise<ConsentState> {
  const response = await apiClient.put("/api/v1/consents", body, {
    headers: { "Idempotency-Key": idempotencyKey },
  })
  return consentStateSchema.parse(response.data)
}

export async function listMyConsentHistory(
  params?: {
    code?: ConsentCode
    scopeId?: string
    page?: number
    size?: number
  },
  signal?: AbortSignal
): Promise<ConsentRecordPage> {
  const response = await apiClient.get("/api/v1/consents/history", {
    params,
    signal,
  })
  return consentRecordPageSchema.parse(response.data)
}

export async function listActiveActionConsentStatements(
  action?: string,
  signal?: AbortSignal
): Promise<ActionConsentStatement[]> {
  const response = await apiClient.get("/api/v1/contracts/consent-statements", {
    params: action ? { action } : undefined,
    signal,
  })
  return z.array(actionConsentStatementSchema).parse(response.data)
}
