import type {
  MutualTerminationProposal,
  MutualTerminationProposalsUsed,
  ParticipantRole,
  TerminationRight,
} from "@/features/contracts/types/contract"
import type { TerminalDecision } from "@/features/contracts/api/remedy"
import type { BreachCase } from "@/features/milestones/api/milestones"
import {
  ALLOWED_BREACH_REPORT_STATUSES,
  isBreachPending,
} from "@/features/milestones/lib/contest"
import {
  consentContent,
  sha256Hex,
} from "@/features/milestones/lib/milestone-consent"
import { isVietnamDayPassed } from "@/features/milestones/lib/presentation"
import type { MilestoneStatus } from "@/features/contracts"
import { TERMINATION_CONTRACT_ID, inspectionRemedy, type Detail } from "./bf04-fixtures"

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
  if (method === "get" && path === "/api/v1/contracts/milestone-funding-failures") {
    if (viewer !== "OPERATOR") return { status: 403, code: "FORBIDDEN" }
    const failed =
      mode === "empty"
        ? []
        : details
            .filter(
              (d) =>
                d.milestone.fundingStatus === "FUNDING_FAILED" &&
                !getState(d.contractId).terminalDecision
            )
            .sort((a, b) => {
              const aPaused =
                !a.milestone.fundingCure ||
                a.milestone.fundingCure.status === "PAUSED" ||
                !a.milestone.fundingCure.deadline
              const bPaused =
                !b.milestone.fundingCure ||
                b.milestone.fundingCure.status === "PAUSED" ||
                !b.milestone.fundingCure.deadline
              if (aPaused !== bPaused) return aPaused ? 1 : -1
              if (aPaused && bPaused) return 0
              return (
                Date.parse(a.milestone.fundingCure!.deadline!) -
                Date.parse(b.milestone.fundingCure!.deadline!)
              )
            })
            .map((d) => ({
              contractId: d.contractId,
              milestoneId: d.milestone.milestoneId,
              milestoneIndex: d.milestone.milestoneIndex,
              buyerOrgName: "Công ty TNHH Cà phê Tây Nguyên",
              sellerOrgName: "HTX Nông nghiệp Ea Kar",
              batchAmount: d.milestone.batchAmount ?? "0.00",
              fundingFailureReason:
                d.milestone.fundingFailureReason ?? "INSUFFICIENT_BALANCE",
              fundingCure: d.milestone.fundingCure ?? null,
            }))
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return {
      status: 200,
      data: {
        items: failed.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: failed.length,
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
  if (
    detail.milestone.fundingStatus !== "FUNDING_FAILED" ||
    getState(contractId).terminalDecision
  ) {
    return { status: 409, code: "MILESTONE_FUNDING_NOT_RETRYABLE" }
  }
  detail.milestone.fundingStatus = "FUNDING_PENDING"
  return { status: 204 }
}

export async function handleForceMajeureMock(
  method: string,
  path: string,
  viewer: string,
  mode: string,
  params: Record<string, unknown>,
  body: unknown,
  details: Detail[]
): Promise<{ status: number; code?: string; data?: unknown } | null> {
  if (method === "get" && path === "/api/v1/arbitration/force-majeure") {
    if (viewer !== "ARBITRATOR") return { status: 403, code: "FORBIDDEN" }
    const pending =
      mode === "empty"
        ? []
        : details
            .filter((d) => d.milestone.status === "FORCE_MAJEURE_PENDING_REVIEW")
            .map((d) => ({
              forceMajeureClaimId:
                d.forceMajeure?.forceMajeureClaimId ?? crypto.randomUUID(),
              contractId: d.contractId,
              milestoneId: d.milestone.milestoneId,
              milestoneIndex: d.milestone.milestoneIndex,
              milestoneStatus: "FORCE_MAJEURE_PENDING_REVIEW" as const,
              fundingStatus: d.milestone.fundingStatus,
              evidenceFileId:
                d.forceMajeure?.evidenceFileId ??
                d.evidence[0]?.fileId ??
                crypto.randomUUID(),
              claimedAt: d.forceMajeure?.claimedAt ?? new Date().toISOString(),
              expectedDeliveryDate: d.milestone.expectedDeliveryDate,
            }))
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return {
      status: 200,
      data: {
        content: pending.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: pending.length,
        totalPages: Math.ceil(pending.length / size),
      },
    }
  }

  const m = path.match(
    /^\/api\/v1\/contracts\/([^/]+)\/milestones\/([^/]+)\/force-majeure(?:\/(resolve))?$/
  )
  if (!m || method !== "post") return null

  const contractId = decodeURIComponent(m[1]!)
  const milestoneId = decodeURIComponent(m[2]!)
  const resolveAction = m[3] === "resolve"
  const detail = details.find(
    (d) =>
      d.contractId === contractId && d.milestone.milestoneId === milestoneId
  )
  if (!detail) return { status: 404, code: "MILESTONE_NOT_FOUND" }

  const payload = (body ?? {}) as {
    evidenceFileId?: string
    decision?: "APPROVED" | "REJECTED"
    consent?: { statementVersion?: string; presentedContentHash?: string }
  }
  if (payload.consent?.statementVersion !== "1.0") {
    return { status: 409, code: "CONSENT_STATEMENT_OUTDATED" }
  }

  const now = new Date().toISOString()

  if (!resolveAction) {
    if (viewer !== "SELLER") return { status: 403, code: "FORBIDDEN" }
    if (
      detail.milestone.status !== "CREATED" &&
      detail.milestone.status !== "IN_PROGRESS"
    ) {
      return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
    }
    const evidenceFileId = payload.evidenceFileId
    if (
      !evidenceFileId ||
      !detail.evidence.some(
        (file) =>
          file.fileId === evidenceFileId &&
          file.status === "READY" &&
          file.uploadedByRole === "SELLER"
      )
    ) {
      return { status: 409, code: "EVIDENCE_NOT_READY" }
    }
    const expected = await sha256Hex(
      consentContent({
        action: "CLAIM_FORCE_MAJEURE",
        milestoneId: detail.milestone.milestoneId,
        evidenceFileId,
      })
    )
    if (payload.consent?.presentedContentHash !== expected) {
      return { status: 409, code: "CONSENT_CONTENT_MISMATCH" }
    }
    detail.milestone.status = "FORCE_MAJEURE_PENDING_REVIEW"
    detail.forceMajeure = {
      forceMajeureClaimId: crypto.randomUUID(),
      evidenceFileId,
      claimedAt: now,
      decision: null,
      resolvedAt: null,
    }
    return { status: 204 }
  }

  if (viewer !== "ARBITRATOR") return { status: 403, code: "FORBIDDEN" }
  if (detail.milestone.status !== "FORCE_MAJEURE_PENDING_REVIEW") {
    return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
  }
  const decision = payload.decision
  if (decision !== "APPROVED" && decision !== "REJECTED") {
    return { status: 400, code: "VALIDATION_FAILED" }
  }
  const expected = await sha256Hex(
    consentContent({
      action: "RESOLVE_FORCE_MAJEURE",
      milestoneId: detail.milestone.milestoneId,
      decision,
    })
  )
  if (payload.consent?.presentedContentHash !== expected) {
    return { status: 409, code: "CONSENT_CONTENT_MISMATCH" }
  }

  detail.forceMajeure = {
    forceMajeureClaimId:
      detail.forceMajeure?.forceMajeureClaimId ?? crypto.randomUUID(),
    evidenceFileId:
      detail.forceMajeure?.evidenceFileId ??
      detail.evidence[0]?.fileId ??
      crypto.randomUUID(),
    claimedAt: detail.forceMajeure?.claimedAt ?? now,
    decision,
    resolvedAt: now,
  }
  if (decision === "APPROVED") {
    const refund =
      detail.milestone.fundingStatus === "LOCKED"
        ? (detail.milestone.batchAmount ?? "0.00")
        : "0.00"
    detail.milestone.status = "SETTLED"
    detail.settlement = {
      path: "DISPUTE_RESOLVED",
      billableQuantityKg: 0,
      sellerAmount: "0.00",
      buyerRefundAmount: refund,
      settledAt: now,
    }
    detail.remedyDecision = {
      ...inspectionRemedy("FINALIZED", "0.00", refund, false),
      decisionSource: "ARBITRATOR",
      breachReasonCode: "FORCE_MAJEURE",
      qualityDisposition: null,
      inspectionFeeParty: null,
    }
  } else {
    detail.milestone.status =
      detail.milestone.fundingStatus === "LOCKED" ? "IN_PROGRESS" : "CREATED"
  }
  return { status: 204 }
}

/** #240 dev mock for reporting overdue delivery, overdue receipt, and other contract breaches. */
export function handleOverdueBreachMock(
  method: string,
  path: string,
  viewer: string,
  contractIds: string[],
  body: unknown,
  details: Detail[],
  breachCases: BreachCase[]
): { status: number; code?: string; message?: string; data?: BreachCase } | null {
  const m = path.match(/^\/api\/v1\/contracts\/([^/]+)\/breach-cases$/)
  if (!m || method !== "post") return null

  const contractId = decodeURIComponent(m[1]!)
  if (!contractIds.includes(contractId)) {
    return { status: 404, code: "CONTRACT_NOT_FOUND" }
  }
  if (viewer !== "BUYER" && viewer !== "SELLER") {
    return { status: 403, code: "FORBIDDEN" }
  }

  const payload = (body ?? {}) as {
    milestoneId?: string
    allegedBreachingRole?: "BUYER" | "SELLER"
    breachReasonCode?: string
    severity?: "MINOR" | "MATERIAL"
    evidenceFileIds?: string[]
  }
  const detail = details.find(
    (d) =>
      d.contractId === contractId &&
      d.milestone.milestoneId === payload.milestoneId
  )
  if (!detail) return { status: 404, code: "MILESTONE_NOT_FOUND" }

  if (
    detail.milestone.status === "FORCE_MAJEURE_PENDING_REVIEW" ||
    (detail.forceMajeure && detail.forceMajeure.resolvedAt === null)
  ) {
    return { status: 409, code: "FORCE_MAJEURE_PENDING" }
  }
  if (!ALLOWED_BREACH_REPORT_STATUSES.has(detail.milestone.status as MilestoneStatus)) {
    return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
  }
  const existing = detail.breachCaseId
    ? breachCases.find((b) => b.breachCaseId === detail.breachCaseId)
    : undefined
  if (existing && isBreachPending(existing)) {
    return { status: 409, code: "BREACH_CASE_ACTION_NOT_ALLOWED" }
  }

  const now = new Date().toISOString()
  const contestDeadline = new Date(Date.now() + 2 * 86_400_000).toISOString()

  if (payload.breachReasonCode === "NON_DELIVERY") {
    if (viewer !== "BUYER") return { status: 400, code: "VALIDATION_FAILED" }
    if (detail.milestone.status !== "IN_PROGRESS") {
      return { status: 409, code: "BREACH_CASE_ACTION_NOT_ALLOWED" }
    }
    if (!isVietnamDayPassed(detail.milestone.effectiveDeliveryDeadline)) {
      const [, mm, dd] = detail.milestone.effectiveDeliveryDeadline.split("-")
      return {
        status: 409,
        code: "BREACH_REPORT_TOO_EARLY",
        message: `Chưa tới hạn giao, báo được từ ${dd ?? ""}/${mm ?? ""}`,
      }
    }
    const created: BreachCase = {
      breachCaseId: crypto.randomUUID(),
      contractId,
      milestoneId: detail.milestone.milestoneId,
      requestedBy: "BUYER",
      allegedBreachingRole: "SELLER",
      breachReasonCode: "NON_DELIVERY",
      severity: "MATERIAL",
      evidenceFileIds: [],
      status: "RESOLVED",
      reportedAt: now,
      resolvedAt: now,
      resolvedBy: null,
      finalBreachingRole: "SELLER",
      decisionSource: "SYSTEM",
      contestStatus: "OPEN",
      contestDeadline,
      computedResolution: null,
    }
    breachCases.push(created)
    detail.breachCaseId = created.breachCaseId
    detail.remedyDecision = {
      ...inspectionRemedy("PENDING_CONTEST", "0.00", "950000000.00", true),
      decisionSource: "SYSTEM",
      breachReasonCode: "NON_DELIVERY",
      qualityDisposition: null,
      inspectionFeeParty: null,
    }
    return { status: 201, data: created }
  }

  if (payload.breachReasonCode === "FAILURE_TO_RECEIVE") {
    if (viewer !== "SELLER") return { status: 400, code: "VALIDATION_FAILED" }
    if (detail.milestone.status !== "SELLER_WEIGHED") {
      return { status: 409, code: "BREACH_CASE_ACTION_NOT_ALLOWED" }
    }
    const windowCloses = detail.sellerDeclaration?.buyerReceiveWindowClosesAt
    if (!windowCloses || Date.parse(windowCloses) > Date.now()) {
      return {
        status: 409,
        code: "BREACH_REPORT_TOO_EARLY",
        message: "Chưa tới hạn nhận hàng để báo bên mua không nhận hàng.",
      }
    }
    const certId = detail.sellerDeclaration?.deliveryCertificateFileId ?? null
    const systemResolved = Boolean(certId)
    const created: BreachCase = {
      breachCaseId: crypto.randomUUID(),
      contractId,
      milestoneId: detail.milestone.milestoneId,
      requestedBy: "SELLER",
      allegedBreachingRole: "BUYER",
      breachReasonCode: "FAILURE_TO_RECEIVE",
      severity: "MATERIAL",
      evidenceFileIds: certId
        ? [certId]
        : (payload.evidenceFileIds ?? []),
      status: systemResolved ? "RESOLVED" : "REPORTED",
      reportedAt: now,
      resolvedAt: systemResolved ? now : null,
      resolvedBy: null,
      finalBreachingRole: systemResolved ? "BUYER" : null,
      decisionSource: systemResolved ? "SYSTEM" : null,
      contestStatus: systemResolved ? "OPEN" : "NOT_APPLICABLE",
      contestDeadline: systemResolved ? contestDeadline : null,
      computedResolution: null,
    }
    breachCases.push(created)
    detail.breachCaseId = created.breachCaseId
    if (systemResolved) {
      detail.remedyDecision = {
        ...inspectionRemedy("PENDING_CONTEST", "950000000.00", "0.00", false),
        decisionSource: "SYSTEM",
        finalBreachingRole: "BUYER",
        breachReasonCode: "FAILURE_TO_RECEIVE",
        qualityDisposition: null,
        inspectionFeeParty: null,
      }
    }
    return { status: 201, data: created }
  }

  if (
    payload.breachReasonCode === "LATE_DELIVERY" ||
    payload.breachReasonCode === "SIDE_SELLING" ||
    payload.breachReasonCode === "WRONGFUL_REJECTION"
  ) {
    const isBuyerReason =
      payload.breachReasonCode === "LATE_DELIVERY" ||
      payload.breachReasonCode === "SIDE_SELLING"
    const expectedViewer = isBuyerReason ? "BUYER" : "SELLER"
    const expectedTarget = isBuyerReason ? "SELLER" : "BUYER"
    if (
      viewer !== expectedViewer ||
      payload.allegedBreachingRole !== expectedTarget
    ) {
      return { status: 400, code: "VALIDATION_FAILED" }
    }
    const severity = payload.severity === "MINOR" ? "MINOR" : "MATERIAL"
    const created: BreachCase = {
      breachCaseId: crypto.randomUUID(),
      contractId,
      milestoneId: detail.milestone.milestoneId,
      requestedBy: viewer,
      allegedBreachingRole: expectedTarget,
      breachReasonCode: payload.breachReasonCode,
      severity,
      evidenceFileIds: payload.evidenceFileIds ?? [],
      status: "REPORTED",
      reportedAt: now,
      resolvedAt: null,
      resolvedBy: null,
      finalBreachingRole: null,
      decisionSource: null,
      contestStatus: "NOT_APPLICABLE",
      contestDeadline: null,
      computedResolution: null,
    }
    breachCases.push(created)
    detail.breachCaseId = created.breachCaseId
    return { status: 201, data: created }
  }

  return { status: 400, code: "VALIDATION_FAILED" }
}
