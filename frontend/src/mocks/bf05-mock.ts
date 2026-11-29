import type {
  MutualTerminationProposal,
  MutualTerminationProposalsUsed,
  ParticipantRole,
  TerminationRight,
} from "@/features/contracts/types/contract"
import type { TerminalDecision } from "@/features/contracts/api/remedy"
import { TERMINATION_CONTRACT_ID, type Detail } from "./bf04-fixtures"

interface TerminationState {
  proposal: MutualTerminationProposal | null
  used: MutualTerminationProposalsUsed
  rights: TerminationRight[]
  terminalDecision: TerminalDecision | null
}

const BLOCKING_STATUSES = new Set([
  "SELLER_WEIGHED",
  "BUYER_RECEIVED",
  "AWAITING_SELLER_RESPONSE",
  "CONTESTED",
  "FORCE_MAJEURE_PENDING_REVIEW",
])

const states = new Map<string, TerminationState>([
  [
    TERMINATION_CONTRACT_ID,
    {
      proposal: null,
      used: { BUYER: 0, SELLER: 0 },
      rights: [
        {
          attributionDecisionId: "ad000000-0000-4000-8000-000000000242",
          breachCaseId: null,
          holderRole: "SELLER",
          breachReasonCode: "FUNDING_FAILURE",
          expiresAt: new Date(Date.now() + 3 * 86_400_000).toISOString(),
          blocked: false,
        },
      ],
      terminalDecision: null,
    },
  ],
])

function getState(contractId: string): TerminationState {
  const existing = states.get(contractId)
  if (existing) return existing
  const fresh: TerminationState = {
    proposal: null,
    used: { BUYER: 0, SELLER: 0 },
    rights: [],
    terminalDecision: null,
  }
  states.set(contractId, fresh)
  return fresh
}

export function terminationReadFields(contractId: string) {
  const state = getState(contractId)
  const proposal =
    state.proposal && Date.parse(state.proposal.expiresAt) > Date.now()
      ? state.proposal
      : null
  return {
    ...(proposal ? { mutualTerminationProposal: proposal } : {}),
    mutualTerminationProposalsUsed: state.used,
    terminationRights: state.rights,
    ...(state.terminalDecision
      ? { terminalDecision: state.terminalDecision }
      : {}),
  }
}

export function handleTerminationMock(
  method: string,
  path: string,
  body: unknown,
  viewer: string,
  contractIds: string[],
  details: Detail[]
): { status: number; code?: string; data?: unknown } | null {
  const m = path.match(
    /^\/api\/v1\/contracts\/([^/]+)\/termination\/(mutual\/propose|mutual\/confirm|execute)$/
  )
  if (!m || method !== "post") return null

  const contractId = decodeURIComponent(m[1]!)
  const action = m[2]!
  if (!contractIds.includes(contractId)) {
    return { status: 404, code: "CONTRACT_NOT_FOUND" }
  }
  if (viewer !== "BUYER" && viewer !== "SELLER") {
    return { status: 403, code: "FORBIDDEN" }
  }
  const role: ParticipantRole = viewer
  const state = getState(contractId)
  if (state.terminalDecision) {
    return { status: 409, code: "CONTRACT_TERMINATING" }
  }
  const milestones = details
    .filter((d) => d.contractId === contractId)
    .map((d) => d.milestone)
  if (
    milestones.some(
      (item) =>
        BLOCKING_STATUSES.has(item.status) ||
        item.fundingStatus === "FUNDING_PENDING"
    )
  ) {
    return { status: 409, code: "MILESTONE_DELIVERY_IN_PROGRESS" }
  }

  const now = new Date()
  const openProposal =
    state.proposal && Date.parse(state.proposal.expiresAt) > now.getTime()
      ? state.proposal
      : null

  if (action === "mutual/propose") {
    if (openProposal) {
      if (openProposal.proposedBy === role) return { status: 204 }
      return { status: 409, code: "MUTUAL_TERMINATION_PROPOSAL_CONFLICT" }
    }
    if (state.used[role] >= 3) {
      return { status: 409, code: "MUTUAL_TERMINATION_PROPOSAL_LIMIT" }
    }
    state.used = { ...state.used, [role]: state.used[role] + 1 }
    state.proposal = {
      proposedBy: role,
      proposedAt: now.toISOString(),
      expiresAt: new Date(now.getTime() + 3 * 86_400_000).toISOString(),
    }
    return { status: 204 }
  }

  if (action === "mutual/confirm") {
    if (!openProposal || openProposal.proposedBy === role) {
      return { status: 409, code: "MUTUAL_TERMINATION_PROPOSAL_CONFLICT" }
    }
    state.proposal = null
    state.terminalDecision = {
      targetStatus: "TERMINATED",
      moneyCleared: false,
      remedyDecision: {
        remedyDecisionId: crypto.randomUUID(),
        status: "FINALIZED",
        decisionSource: "MUTUAL",
        finalBreachingRole: null,
        breachReasonCode: "MUTUAL_EXIT",
        qualityDisposition: null,
        penaltyAmount: "0.00",
        penaltyDebtAmount: "0.00",
        inspectionFeeParty: null,
        settledMilestoneCount: milestones.filter((x) => x.status === "SETTLED")
          .length,
        createdAt: now.toISOString(),
        finalizedAt: now.toISOString(),
        remedyLegs: [
          {
            remedyLegId: crypto.randomUUID(),
            remedyType: "PAYMENT_REFUND",
            fundType: "BUYER_DEPOSIT",
            role: "BUYER",
            amount: "47500000.00",
          },
          {
            remedyLegId: crypto.randomUUID(),
            remedyType: "PAYMENT_REFUND",
            fundType: "MILESTONE_PAYMENT",
            role: "BUYER",
            amount: "950000000.00",
          },
        ],
      },
    }
    return { status: 204 }
  }

  const req = (body ?? {}) as {
    terminationType?: string
    attributionDecisionId?: string
  }
  const right = state.rights.find(
    (item) => item.attributionDecisionId === req.attributionDecisionId
  )
  if (!right || req.terminationType !== "TERMINATION_FOR_BREACH") {
    return { status: 409, code: "TERMINATION_BASIS_INVALID" }
  }
  if (right.holderRole !== role) {
    return { status: 403, code: "FORBIDDEN" }
  }
  if (right.blocked) {
    return { status: 409, code: "TERMINATION_RIGHT_BLOCKED" }
  }
  if (right.expiresAt && Date.parse(right.expiresAt) <= now.getTime()) {
    return { status: 409, code: "TERMINATION_RIGHT_EXPIRED" }
  }
  const breachingRole: ParticipantRole = role === "BUYER" ? "SELLER" : "BUYER"
  state.terminalDecision = {
    targetStatus: "TERMINATED",
    moneyCleared: false,
    remedyDecision: {
      remedyDecisionId: crypto.randomUUID(),
      status: "FINALIZED",
      decisionSource: "SYSTEM",
      finalBreachingRole: breachingRole,
      breachReasonCode: right.breachReasonCode,
      qualityDisposition: null,
      penaltyAmount: "76000000.00",
      penaltyDebtAmount: "28500000.00",
      inspectionFeeParty: null,
      settledMilestoneCount: milestones.filter((x) => x.status === "SETTLED")
        .length,
      createdAt: now.toISOString(),
      finalizedAt: now.toISOString(),
      remedyLegs: [
        {
          remedyLegId: crypto.randomUUID(),
          remedyType: "DEPOSIT_FORFEITURE",
          fundType: "BUYER_DEPOSIT",
          role,
          amount: "47500000.00",
        },
        {
          remedyLegId: crypto.randomUUID(),
          remedyType: "PAYMENT_REFUND",
          fundType: "MILESTONE_PAYMENT",
          role: "BUYER",
          amount: "950000000.00",
        },
      ],
    },
  }
  return { status: 204 }
}

export function handleFundingMock(
  method: string,
  path: string,
  viewer: string,
  mode: string,
  params: Record<string, unknown>,
  details: Detail[]
): { status: number; code?: string; data?: unknown } | null {
  if (method === "get" && path === "/api/v1/operations/milestones/funding-failed") {
    if (viewer !== "OPERATOR") return { status: 403, code: "FORBIDDEN" }
    const failed =
      mode === "empty"
        ? []
        : details
            .filter((d) => d.milestone.fundingStatus === "FUNDING_FAILED")
            .map((d) => ({
              contractId: d.contractId,
              milestoneId: d.milestone.milestoneId,
              milestoneIndex: d.milestone.milestoneIndex,
              batchAmount: d.milestone.batchAmount,
              fundingScheduledDate: d.milestone.fundingScheduledDate,
              failedAt: d.fundingCure?.failedAt ?? new Date().toISOString(),
              cureDeadline:
                d.fundingCure?.cureDeadline ??
                new Date(Date.now() + 2 * 86_400_000).toISOString(),
              curePaused: d.fundingCure?.curePaused ?? false,
              failureReason:
                d.fundingCure?.failureReason ?? "INSUFFICIENT_BALANCE",
            }))
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return {
      status: 200,
      data: {
        content: failed.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: failed.length,
        totalPages: Math.ceil(failed.length / size),
      },
    }
  }

  const m = path.match(
    /^\/api\/v1\/contracts\/([^/]+)\/milestones\/([^/]+)\/funding\/retry$/
  )
  if (!m || method !== "post") return null
  if (viewer !== "OPERATOR") return { status: 403, code: "FORBIDDEN" }
  const contractId = decodeURIComponent(m[1]!)
  const milestoneId = decodeURIComponent(m[2]!)
  const detail = details.find(
    (d) =>
      d.contractId === contractId && d.milestone.milestoneId === milestoneId
  )
  if (!detail) return { status: 404, code: "MILESTONE_NOT_FOUND" }
  if (detail.milestone.fundingStatus !== "FUNDING_FAILED") {
    return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
  }
  detail.milestone.fundingStatus = "FUNDING_PENDING"
  return { status: 204 }
}
