import type { TerminalDecision } from "../api/remedy"

export type ParticipantRole = "BUYER" | "SELLER"
export type Fields = Record<string, unknown>

/** ContractResponse.status of golden-flow-api.yaml. */
export type ContractStatus =
  | "OFFERED"
  | "NEGOTIATING"
  | "SIGNED"
  | "ACTIVE"
  | "REPLACEMENT_PENDING"
  | "SUPERSEDE_REFUND_PENDING"
  | "ACTIVATION_REFUND_PENDING"
  | "SETTLED"
  | "TERMINATED"
  | "WITHDRAWN"
  | "SUPERSEDED"
  | "ACTIVATION_FAILED"

export type MilestoneStatus =
  | "CREATED"
  | "IN_PROGRESS"
  | "SELLER_WEIGHED"
  | "BUYER_RECEIVED"
  | "AWAITING_SELLER_RESPONSE"
  | "CONTESTED"
  | "FORCE_MAJEURE_PENDING_REVIEW"
  | "SETTLED"

export type FundingStatus =
  "NOT_REQUESTED" | "FUNDING_PENDING" | "LOCKED" | "FUNDING_FAILED"

export type FundingCureStatus = "RUNNING" | "PAUSED" | "BREACH_DECIDED"

export interface FundingCure {
  status: FundingCureStatus
  deadline: string | null
}

/** MilestoneResponse of golden-flow-api.yaml (+ issue 239 fundingCure extension). Money stays a decimal string. */
export interface Milestone {
  milestoneId: string
  milestoneIndex: number
  status: MilestoneStatus
  fundingStatus: FundingStatus
  fundingScheduledDate: string
  committedQuantity: number
  batchAmount: string | null
  effectiveUnitPrice: string
  acceptedPriceAdjustment: Fields | null
  expectedDeliveryDate: string
  graceDays: number
  fundingDelayBusinessDays: number
  effectiveDeliveryDeadline: string
  fundingFailureReason?: string | null
  fundingCure?: FundingCure | null
}

export interface ActivationRecovery {
  depositLockFailedAt: string
  oneSidedCancelAllowedFrom: string
  cancelRequestedBy: ParticipantRole[]
}

export interface MutualTerminationProposal {
  proposedBy: ParticipantRole
  proposedAt: string
  expiresAt: string
}

export interface ProposalsUsed {
  BUYER: number
  SELLER: number
}

export type MutualTerminationProposalsUsed = ProposalsUsed

export interface ReplacementProposal {
  replacementContractId: string
  proposedBy: ParticipantRole
  proposedAt: string
  expiresAt: string
  confirmedAt: string | null
}

export interface TerminationRight {
  attributionDecisionId: string
  breachCaseId: string | null
  holderRole: ParticipantRole
  breachReasonCode: string
  expiresAt: string | null
  blocked: boolean
}

export interface Contract {
  id: string
  listingId: string
  buyerId: string
  sellerId: string
  /** Phase 1 rows only; ContractResponse carries no organisation names. */
  buyerName?: string
  sellerName?: string
  productName?: string
  status: string
  /** "legacy" = Phase 1 row answered with its old body; read only. */
  generation: "legacy" | "coffee"
  terms: Fields
  hash: string | null
  reservedQuantity?: string
  milestones: Milestone[]
  activationRecovery?: ActivationRecovery
  terminalDecision?: TerminalDecision
  mutualTerminationProposal?: MutualTerminationProposal
  mutualTerminationProposalsUsed?: ProposalsUsed
  terminationRights?: TerminationRight[]
  replacesContractId?: string
  supersededByContractId?: string
  replacementProposal?: ReplacementProposal
  replacementProposalsUsed?: ProposalsUsed
  offerExpiresAt?: string | null
  /**
   * Signatures on the current hash (`signedBy`, planned in golden-flow-api.yaml). Undefined while the server does not
   * send it: then nobody can tell from the contract who has signed.
   */
  signedBy?: ContractSignature[]
}
export interface ContractSignature {
  role: ParticipantRole
  signedAt: string
}
export interface ContractPage {
  content: Contract[]
  page: number
  size: number
  totalPages: number
  totalElements: number
}
/** A server-owned checkbox statement, shown word for word. */
export interface Consent {
  action: string
  version: string
  text: string
  contractId: string
  contentHash: string
}
export interface Challenge {
  otpId: string
  expiresAt: string
}
