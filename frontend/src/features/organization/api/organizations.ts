import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const orgPermissionSchema = z.enum(["TRADE", "SIGN", "ADMINISTER"])
export type OrgPermission = z.infer<typeof orgPermissionSchema>

export const orgTypeSchema = z.enum(["ENTERPRISE", "HOUSEHOLD"])
export type OrgType = z.infer<typeof orgTypeSchema>

export const orgStatusSchema = z.enum([
  "PENDING_REVIEW",
  "VERIFIED",
  "REJECTED",
  "SUSPENDED",
])
export type OrgStatus = z.infer<typeof orgStatusSchema>

export const taxLookupResultSchema = z.object({
  taxCode: z.string(),
  legalName: z.string().nullable().optional().default(null),
  internationalName: z.string().nullable().optional().default(null),
  shortName: z.string().nullable().optional().default(null),
  address: z.string().nullable().optional().default(null),
  taxStatus: z.enum([
    "VALID_ACTIVE",
    "INVALID",
    "INACTIVE",
    "SOURCE_UNAVAILABLE",
    "EXPIRED_RECHECK_REQUIRED",
  ]),
  method: z
    .enum(["CASSO", "OPERATOR_MANUAL"])
    .optional()
    .default("CASSO"),
  expiresAt: z.string().nullable().optional().default(null),
  checkedByOperatorId: z.string().nullable().optional().default(null),
  lookupReference: z.string().nullable().optional().default(null),
  registryStatusText: z.string().nullable().optional().default(null),
  checkedAt: z.string(),
  source: z.string(),
  sourceUpdatedAt: z.string().nullable().optional().default(null),
})
export type TaxLookupResult = z.infer<typeof taxLookupResultSchema>

export interface ManualTaxLookupInput {
  taxStatus: "VALID_ACTIVE" | "INVALID" | "INACTIVE"
  legalName: string
  address?: string | null
  registryStatusText?: string | null
  source: string
  lookupReference: string
  checkedAt: string
}

export const myOrganizationSchema = z.object({
  organizationId: z.string().min(1),
  legalName: z.string(),
  taxCode: z.string(),
  organizationType: orgTypeSchema,
  tradingRole: z.enum(["BUYER", "SELLER"]),
  status: orgStatusSchema,
  lockedUntil: z.string().nullable().optional().default(null),
  // Null when the legal representative applied in person without typing the name.
  legalRepresentativeName: z.string().nullish(),
  legalRepresentativeHasAccount: z.boolean().optional().default(false),
  isLegalRepresentative: z.boolean(),
  myPermissions: z.array(orgPermissionSchema),
  myAuthorizationExpiresAt: z.string().nullable().optional().default(null),
  signersInEffect: z.number().int().min(0).optional().default(1),
  taxVerification: taxLookupResultSchema.nullable().optional().default(null),
})
export type MyOrganization = z.infer<typeof myOrganizationSchema>

export const orgMemberSchema = z.object({
  userId: z.string().min(1),
  displayName: z.string(),
  email: z.string().nullable().optional().default(null),
  permissions: z.array(orgPermissionSchema),
  isLegalRepresentative: z.boolean(),
  authorizationExpiresAt: z.string().nullable().optional().default(null),
  suspended: z.boolean().optional().default(false),
  joinedAt: z.string(),
})
export type OrgMember = z.infer<typeof orgMemberSchema>

export const orgInvitationSchema = z.object({
  invitationId: z.string().min(1),
  organizationId: z.string().min(1),
  organizationName: z.string(),
  email: z.string(),
  permissions: z.array(z.enum(["TRADE", "ADMINISTER"])),
  status: z.enum(["PENDING", "ACCEPTED", "DECLINED", "CANCELLED", "EXPIRED"]),
  expiresAt: z.string(),
})
export type OrgInvitation = z.infer<typeof orgInvitationSchema>

export const orgAuthorizationSchema = z.object({
  authorizationId: z.string().min(1),
  memberUserId: z.string().min(1),
  permissions: z.array(z.enum(["SIGN", "ADMINISTER"])),
  letterNumber: z.string().nullable().optional().default(null),
  status: z.enum([
    "IN_REVIEW",
    "NEEDS_MORE_DOCUMENTS",
    "ACTIVE",
    "EXPIRED",
    "REVOKED",
    "REJECTED",
  ]),
  expiresAt: z.string(),
  revokedAt: z.string().nullable().optional().default(null),
  revokedBy: z
    .enum([
      "ADMINISTER",
      "LEGAL_REPRESENTATIVE",
      "OPERATOR_ON_REPRESENTATIVE_REQUEST",
    ])
    .nullable()
    .optional()
    .default(null),
})
export type OrgAuthorization = z.infer<typeof orgAuthorizationSchema>

export const orgReviewCheckSchema = z.object({
  subject: z.enum([
    "LEGAL_ENTITY",
    "LEGAL_REPRESENTATIVE",
    "AUTHORIZATION_SCOPE",
    "AUTHORIZATION_EXPIRY",
    "APPLICANT_IDENTITY",
  ]),
  source: z.string(),
  result: z.enum(["MATCH", "MISMATCH", "UNAVAILABLE"]),
  checkedAt: z.string(),
})

export const orgReviewProposalSchema = z.object({
  outcome: z.enum([
    "APPROVE",
    "REQUEST_DOCUMENTS",
    "REJECT",
    "SEND_TO_ENHANCED_REVIEW",
  ]),
  checks: z.array(orgReviewCheckSchema),
  requestedDocuments: z.array(z.string()).optional().default([]),
  reason: z.string().nullable().optional().default(null),
})
export type OrgReviewProposal = z.infer<typeof orgReviewProposalSchema>

export const orgReviewSchema = z.object({
  reviewId: z.string().min(1),
  kind: z.enum([
    "APPLICATION",
    "AUTHORIZATION",
    "REPRESENTATIVE_CHANGE",
    "REPRESENTATIVE_REQUEST",
    "PROFILE_CHANGE",
  ]),
  stage: z.enum([
    "WAITING_MAKER",
    "WAITING_CHECKER",
    "NEEDS_MORE_DOCUMENTS",
    "ENHANCED_REVIEW",
    "APPROVED",
    "REJECTED",
  ]),
  taxCode: z.string(),
  existingOrganizationId: z.string().nullable().optional().default(null),
  applicantUserId: z.string().nullable().optional().default(null),
  submission: z
    .object({
      accountHolderMatchesLegalName: z.boolean().nullable().optional(),
    })
    .passthrough()
    .nullable()
    .optional()
    .default(null),
  documentIds: z.array(z.string()).optional().default([]),
  taxVerification: taxLookupResultSchema.nullable().optional().default(null),
  anomalySignals: z
    .array(
      z.enum([
        "SHARED_TAX_CODE_ACCOUNTS",
        "DUPLICATE_DOCUMENT_HASH",
        "REPRESENTATIVE_MISMATCH",
        "SHARED_CONTACT",
        "FREQUENT_CHANGES",
      ])
    )
    .optional()
    .default([]),
  makerOperatorId: z.string().nullable().optional().default(null),
  proposal: orgReviewProposalSchema.nullable().optional().default(null),
  checkerOperatorId: z.string().nullable().optional().default(null),
  createdAt: z.string(),
  decidedAt: z.string().nullable().optional().default(null),
})
export type OrgReview = z.infer<typeof orgReviewSchema>

export const orgReviewPageSchema = z.object({
  content: z.array(orgReviewSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type OrgReviewPage = z.infer<typeof orgReviewPageSchema>

export async function lookupTaxCode(
  taxCode: string,
  idempotencyKey = newIdempotencyKey()
): Promise<TaxLookupResult> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/organizations/tax-lookup",
    { taxCode },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return taxLookupResultSchema.parse(data)
}

export async function getMyOrganization(
  signal?: AbortSignal
): Promise<MyOrganization> {
  const { data } = await apiClient.get<unknown>("/api/v1/organizations/me", {
    signal,
  })
  return myOrganizationSchema.parse(data)
}

export async function listMyOrganizationMembers(
  signal?: AbortSignal
): Promise<OrgMember[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/organizations/me/members",
    { signal }
  )
  return z.array(orgMemberSchema).parse(data)
}

export async function setMemberTradePermission(
  userId: string,
  granted: boolean,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.put(
    `/api/v1/organizations/me/members/${encodeURIComponent(userId)}/trade-permission`,
    { granted },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function removeOrganizationMember(
  userId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.delete(
    `/api/v1/organizations/me/members/${encodeURIComponent(userId)}`,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export type RevocableOrgPermission = "SIGN" | "ADMINISTER"

export interface RevokeMemberAuthorizationInput {
  permissions: RevocableOrgPermission[]
  reason?: string | null
}

export async function revokeMemberAuthorization(
  userId: string,
  input: RevokeMemberAuthorizationInput,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  const uniquePermissions = Array.from(new Set(input.permissions))
  await apiClient.post(
    `/api/v1/organizations/me/members/${encodeURIComponent(userId)}/authorization/revoke`,
    {
      permissions: uniquePermissions,
      reason: input.reason?.trim() || null,
    },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function listMyOrganizationInvitations(
  signal?: AbortSignal
): Promise<OrgInvitation[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/organizations/me/invitations",
    { signal }
  )
  return z.array(orgInvitationSchema).parse(data)
}

export async function inviteOrganizationMember(
  email: string,
  permissions: ("TRADE" | "ADMINISTER")[],
  idempotencyKey = newIdempotencyKey()
): Promise<OrgInvitation> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/organizations/me/invitations",
    { email, permissions },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return orgInvitationSchema.parse(data)
}

export async function cancelOrganizationInvitation(
  invitationId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.delete(
    `/api/v1/organizations/me/invitations/${encodeURIComponent(invitationId)}`,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function listReceivedOrganizationInvitations(
  signal?: AbortSignal
): Promise<OrgInvitation[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/organizations/invitations/received",
    { signal }
  )
  return z.array(orgInvitationSchema).parse(data)
}

export async function acceptOrganizationInvitation(
  invitationId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    `/api/v1/organizations/invitations/${encodeURIComponent(invitationId)}/accept`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function declineOrganizationInvitation(
  invitationId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    `/api/v1/organizations/invitations/${encodeURIComponent(invitationId)}/decline`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function listMyOrganizationAuthorizations(
  signal?: AbortSignal
): Promise<OrgAuthorization[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/organizations/me/authorizations",
    { signal }
  )
  return z.array(orgAuthorizationSchema).parse(data)
}

export async function listOrganizationReviews(
  params: { kind?: string; stage?: string; page?: number; size?: number } = {},
  signal?: AbortSignal
): Promise<OrgReviewPage> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/organizations/reviews",
    {
      params: {
        ...(params.kind ? { kind: params.kind } : {}),
        ...(params.stage ? { stage: params.stage } : {}),
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
      signal,
    }
  )
  return orgReviewPageSchema.parse(data)
}

export async function proposeOrganizationReviewDecision(
  reviewId: string,
  proposal: OrgReviewProposal,
  idempotencyKey = newIdempotencyKey()
): Promise<OrgReview> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/organizations/reviews/${encodeURIComponent(reviewId)}/proposal`,
    proposal,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return orgReviewSchema.parse(data)
}

export interface ApproveOrganizationReviewInput {
  approve: boolean
  note?: string | null
  overrideReason?: string | null
}

export async function approveOrganizationReview(
  reviewId: string,
  input: ApproveOrganizationReviewInput,
  idempotencyKey = newIdempotencyKey()
): Promise<OrgReview> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/organizations/reviews/${encodeURIComponent(reviewId)}/approval`,
    {
      approve: input.approve,
      note: input.note?.trim() || null,
      overrideReason: input.overrideReason?.trim() || null,
    },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return orgReviewSchema.parse(data)
}

export async function downloadOrganizationReviewDocument(
  reviewId: string,
  documentId: string
): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(
    `/api/v1/admin/organizations/reviews/${encodeURIComponent(reviewId)}/documents/${encodeURIComponent(documentId)}`,
    { responseType: "blob" }
  )
  return data
}

export async function recheckReviewTaxCode(
  reviewId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<TaxLookupResult> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/organizations/reviews/${encodeURIComponent(reviewId)}/tax-lookup`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return taxLookupResultSchema.parse(data)
}

export async function recordManualTaxLookup(
  reviewId: string,
  input: ManualTaxLookupInput,
  idempotencyKey = newIdempotencyKey()
): Promise<TaxLookupResult> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/organizations/reviews/${encodeURIComponent(reviewId)}/tax-lookup/manual`,
    input,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return taxLookupResultSchema.parse(data)
}

export async function recheckOrganizationTaxCode(
  organizationId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<TaxLookupResult> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/organizations/${encodeURIComponent(organizationId)}/tax-lookup`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return taxLookupResultSchema.parse(data)
}
