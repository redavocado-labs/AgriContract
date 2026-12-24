import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { terminalDecisionSchema } from "./remedy"
import type {
  Contract,
  ContractPage,
  Fields,
  FundingCure,
  Milestone,
  ParticipantRole,
} from "../types/contract"

const fields = z.record(z.string(), z.unknown())
const money2 = z.string().regex(/^\d+\.\d{2}$/)
const date = z.string().regex(/^\d{4}-\d{2}-\d{2}$/)
// MilestoneResponse (golden-flow-api.yaml), additionalProperties: false.
export const milestoneSchema = z.object({
  milestoneId: z.string().min(1),
  milestoneIndex: z.number().int().min(1),
  status: z.enum([
    "CREATED",
    "IN_PROGRESS",
    "SELLER_WEIGHED",
    "BUYER_RECEIVED",
    "AWAITING_SELLER_RESPONSE",
    "CONTESTED",
    "FORCE_MAJEURE_PENDING_REVIEW",
    "SETTLED",
  ]),
  fundingStatus: z.enum([
    "NOT_REQUESTED",
    "FUNDING_PENDING",
    "LOCKED",
    "FUNDING_FAILED",
  ]),
  fundingScheduledDate: date,
  committedQuantity: z.number().positive(),
  batchAmount: money2.nullable(),
  effectiveUnitPrice: money2,
  acceptedPriceAdjustment: fields.nullable(),
  expectedDeliveryDate: date,
  graceDays: z.number().int().nonnegative(),
  fundingDelayBusinessDays: z.number().int().nonnegative(),
  effectiveDeliveryDeadline: date,
})
// issue 239 milestone read-model extension (kept separate from milestoneSchema so frozen-contracts.test.ts
// keeps checking the frozen MilestoneResponse keys until issue 239 docs PR merges).
export const milestoneFundingExtensionSchema = z.object({
  fundingFailureReason: z.string().min(1).nullable().optional(),
  fundingCure: z
    .object({
      status: z.enum(["RUNNING", "PAUSED", "BREACH_DECIDED"]),
      deadline: z.string().min(1).nullable(),
    })
    .nullable()
    .optional(),
})
export function mapMilestone(value: unknown): Milestone {
  const base = milestoneSchema.parse(value)
  const ext = milestoneFundingExtensionSchema.parse(value)
  return {
    ...base,
    fundingFailureReason: ext.fundingFailureReason ?? null,
    fundingCure: (ext.fundingCure as FundingCure | null | undefined) ?? null,
  }
}
const activationRecovery = z.object({
  depositLockFailedAt: z.string(),
  oneSidedCancelAllowedFrom: z.string(),
  cancelRequestedBy: z.array(z.enum(["BUYER", "SELLER"])),
})
const mutualTerminationProposal = z.object({
  proposedBy: z.enum(["BUYER", "SELLER"]),
  proposedAt: z.string(),
  expiresAt: z.string(),
})
const proposalsUsed = z.object({
  BUYER: z.number().int().min(0).max(3),
  SELLER: z.number().int().min(0).max(3),
})
const replacementProposal = z.object({
  replacementContractId: z.string().min(1),
  proposedBy: z.enum(["BUYER", "SELLER"]),
  proposedAt: z.string(),
  expiresAt: z.string(),
  confirmedAt: z.string().nullable(),
})
const terminationRight = z.object({
  attributionDecisionId: z.string().min(1),
  breachCaseId: z.string().nullable(),
  holderRole: z.enum(["BUYER", "SELLER"]),
  breachReasonCode: z.string().min(1),
  expiresAt: z.string().nullable(),
  blocked: z.boolean(),
})
/**
 * ContractResponse for a coffee contract; a Phase 1 row answers its old body
 * (organisation names, no signedContentHash) and stays read only. Both are raw
 * DTOs without the old success/data wrapper (D32).
 */
const wire = z.object({
  contractId: z.string().min(1),
  listingId: z.string().min(1),
  buyerId: z.string().min(1),
  sellerId: z.string().min(1),
  status: z.string().min(1),
  terms: fields.nullable(),
  buyerOrgName: z.string().nullish(),
  sellerOrgName: z.string().nullish(),
  productName: z.string().nullish(),
  signedContentHash: z
    .string()
    .regex(/^[a-f0-9]{64}$/)
    .nullish(),
  reservedQuantity: z.union([z.number().finite(), z.string()]).nullish(),
  milestones: z.array(z.unknown()).optional(),
  activationRecovery: activationRecovery.nullish(),
  terminalDecision: terminalDecisionSchema.nullish(),
  mutualTerminationProposal: mutualTerminationProposal.nullish(),
  mutualTerminationProposalsUsed: proposalsUsed.nullish(),
  terminationRights: z.array(terminationRight).nullish(),
  replacesContractId: z.string().min(1).nullish(),
  supersededByContractId: z.string().min(1).nullish(),
  replacementProposal: replacementProposal.nullish(),
  replacementProposalsUsed: proposalsUsed.nullish(),
  offerExpiresAt: z.string().nullish(),
  // planned (golden-flow-api.yaml ContractResponse.signedBy); extra planned sub-fields are ignored
  signedBy: z
    .array(
      z.object({
        role: z.enum(["BUYER", "SELLER"]),
        signedAt: z.string().min(1),
      })
    )
    .max(2)
    .nullish(),
})

export function mapContract(value: unknown, userId: string): Contract {
  const data = wire.parse(value)
  if (data.buyerId !== userId && data.sellerId !== userId)
    throw new Error("Bạn không phải là một bên của hợp đồng này.")
  const coffee =
    typeof value === "object" &&
    value !== null &&
    Object.prototype.hasOwnProperty.call(value, "signedContentHash")
  return {
    id: data.contractId,
    listingId: data.listingId,
    buyerId: data.buyerId,
    sellerId: data.sellerId,
    buyerName: data.buyerOrgName || undefined,
    sellerName: data.sellerOrgName || undefined,
    productName: data.productName || undefined,
    status: data.status,
    generation: coffee ? "coffee" : "legacy",
    terms: data.terms ?? {},
    hash: data.signedContentHash ?? null,
    reservedQuantity:
      data.reservedQuantity == null ? undefined : String(data.reservedQuantity),
    milestones: (data.milestones ?? []).map(mapMilestone),
    activationRecovery: data.activationRecovery ?? undefined,
    terminalDecision: data.terminalDecision ?? undefined,
    mutualTerminationProposal: data.mutualTerminationProposal ?? undefined,
    mutualTerminationProposalsUsed:
      data.mutualTerminationProposalsUsed ?? undefined,
    terminationRights: data.terminationRights ?? undefined,
    replacesContractId: data.replacesContractId ?? undefined,
    supersededByContractId: data.supersededByContractId ?? undefined,
    replacementProposal: data.replacementProposal ?? undefined,
    replacementProposalsUsed: data.replacementProposalsUsed ?? undefined,
    offerExpiresAt: data.offerExpiresAt ?? null,
    signedBy: data.signedBy ?? undefined,
  }
}
export function mapContractPage(
  value: unknown,
  userId: string,
  role: ParticipantRole
): ContractPage {
  const data = z
    .object({
      content: z.array(z.unknown()),
      page: z.number().int().nonnegative(),
      size: z.number().int().positive(),
      totalPages: z.number().int().nonnegative(),
      totalElements: z.number().int().nonnegative(),
    })
    .parse(value)
  const content = data.content.map((item) => mapContract(item, userId))
  if (
    content.some(
      (item) => (role === "BUYER" ? item.buyerId : item.sellerId) !== userId
    )
  )
    throw new Error("Danh sách trả về không khớp vai trò đang chọn.")
  return {
    content,
    page: data.page,
    size: data.size,
    totalPages: data.totalPages,
    totalElements: data.totalElements,
  }
}
const path = (id: string) => `/api/v1/contracts/${encodeURIComponent(id)}`
export interface ListContractsFilter {
  role: ParticipantRole
  status?: string
  q?: string
  needsMySignature?: boolean
  from?: string
  to?: string
  page?: number
  size?: number
}

export async function listContracts(
  userId: string,
  filterOrRole: ListContractsFilter | ParticipantRole,
  statusOrSignal?: string | AbortSignal,
  page = 0,
  signal?: AbortSignal
) {
  const filter: ListContractsFilter =
    typeof filterOrRole === "string"
      ? {
          role: filterOrRole,
          status: typeof statusOrSignal === "string" ? statusOrSignal : undefined,
          page,
        }
      : filterOrRole
  const effectiveSignal =
    typeof filterOrRole === "string"
      ? signal
      : statusOrSignal instanceof AbortSignal
        ? statusOrSignal
        : signal
  const trimmedQ = filter.q?.trim()
  const response = await apiClient.get("/api/v1/contracts", {
    params: {
      role: filter.role,
      ...(filter.status ? { status: filter.status } : {}),
      ...(trimmedQ ? { q: trimmedQ.slice(0, 100) } : {}),
      ...(filter.needsMySignature ? { needsMySignature: true } : {}),
      ...(filter.from ? { from: filter.from } : {}),
      ...(filter.to ? { to: filter.to } : {}),
      page: filter.page ?? 0,
      size: filter.size ?? 20,
    },
    signal: effectiveSignal,
  })
  return mapContractPage(response.data, userId, filter.role)
}
export async function getContract(
  id: string,
  userId: string,
  signal?: AbortSignal
) {
  const response = await apiClient.get(path(id), { signal })
  const contract = mapContract(response.data, userId)
  if (contract.id !== id)
    throw new Error("Phản hồi không khớp mã hợp đồng yêu cầu.")
  return contract
}

// Exact allowlist from ContractTermsInput. Never send derived/template fields.
export const inputKeys = [
  "agreedPrice",
  "currency",
  "milestoneSchedule",
  "qualityTerms",
  "deliveryTerms",
  "inspectionTerms",
  "priceBand",
  "priceAdjustmentRule",
  "toleranceRate",
  "shortfallPenaltyThreshold",
  "buyerPenaltyRate",
  "sellerPenaltyRate",
  "forceMajeureReportWindowDays",
  "buyerConfirmWindowDays",
  "fundingLeadBusinessDays",
  "buyerDepositRate",
  "disputeFloorReleaseRate",
  "sellerDepositRate",
  "level2InspectorOrg",
  "legalProfile",
] as const
export function termsInput(snapshot: Fields, agreedPrice: string): Fields {
  const input: Fields = {}
  for (const key of inputKeys) {
    // fundingLeadBusinessDays defaults to 7 when omitted; level2InspectorOrg is nullable.
    if (key === "fundingLeadBusinessDays" && snapshot[key] == null) continue
    if (!(key in snapshot) && key !== "level2InspectorOrg")
      throw new Error("Điều khoản chưa đầy đủ; vui lòng tải lại.")
    input[key] = snapshot[key] ?? null
  }
  input.agreedPrice = agreedPrice
  return input
}
export function assertTermsAllowlist(terms: Fields) {
  if (
    Object.keys(terms).some(
      (field) => !inputKeys.includes(field as (typeof inputKeys)[number])
    )
  )
    throw new Error("Không được gửi trường do máy chủ quản lý.")
}

/** PATCH /terms before the first signature (#93); 409 CONTRACT_TERMS_FROZEN after it. */
export async function patchTerms(
  id: string,
  input: Fields,
  key: string,
  userId: string
) {
  assertTermsAllowlist(input)
  const response = await apiClient.patch(`${path(id)}/terms`, input, {
    headers: { "Idempotency-Key": key },
  })
  const contract = mapContract(response.data, userId)
  if (contract.id !== id) throw new Error("Phản hồi không khớp hợp đồng.")
  return contract
}

/** WITHDRAW_OFFER (issue 233): either party, before the second signature. 204, no body. */
export async function withdrawOffer(id: string, key: string) {
  const response = await apiClient.post(`${path(id)}/withdraw`, undefined, {
    headers: { "Idempotency-Key": key },
  })
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận rút đề nghị. Vui lòng tải lại.")
}

/** createContract (issue 232): BUYER offers on a listing; 201 with ContractResponse. */
export async function createContract(
  request: {
    listingId: string
    listingVersionToken: string
    terms: Fields
    offerValidityBusinessDays?: number
  },
  key: string,
  userId: string
) {
  assertTermsAllowlist(request.terms)
  const response = await apiClient.post("/api/v1/contracts", request, {
    headers: { "Idempotency-Key": key },
  })
  const contract = mapContract(response.data, userId)
  if (contract.listingId !== request.listingId || contract.buyerId !== userId)
    throw new Error("Phản hồi không khớp đề nghị đã gửi.")
  return contract
}
