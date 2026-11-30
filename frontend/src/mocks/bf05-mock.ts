import type {
  Milestone,
  MutualTerminationProposal,
  MutualTerminationProposalsUsed,
  ParticipantRole,
  ProposalsUsed,
  ReplacementProposal,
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
import {
  addVietnamBusinessDays,
  isVietnamDayPassed,
  vietnamTodayYmd,
} from "@/features/milestones/lib/presentation"
import type { MilestoneStatus } from "@/features/contracts"
import {
  BUYER_ID,
  SELLER_ID,
  TERMINATION_CONTRACT_ID,
  contractTerms,
  inspectionRemedy,
  type Detail,
} from "./bf04-fixtures"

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
): { status: number; code?: string; message?: string; data?: unknown } | null {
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
    const rState = getReplacementState(contractId)
    if (
      rState.statusOverride ||
      (rState.proposal && Date.parse(rState.proposal.expiresAt) > now.getTime())
    ) {
      return {
        status: 409,
        code: "REPLACEMENT_PROPOSAL_CONFLICT",
        message: "Hợp đồng đang có đề xuất thay thế mở.",
      }
    }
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
): { status: number; code?: string; message?: string; data?: unknown } | null {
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
  if (
    detail.milestone.fundingStatus !== "FUNDING_FAILED" ||
    getState(contractId).terminalDecision
  ) {
    return { status: 409, code: "MILESTONE_FUNDING_NOT_RETRYABLE" }
  }
  detail.milestone.fundingStatus = "FUNDING_PENDING"
  return { status: 204 }
}

const fmPreviousStatus = new Map<string, MilestoneStatus>()

export async function handleForceMajeureMock(
  method: string,
  path: string,
  viewer: string,
  mode: string,
  params: Record<string, unknown>,
  body: unknown,
  details: Detail[],
  breachCases: BreachCase[],
  actorUserId: string
): Promise<{ status: number; code?: string; message?: string; data?: unknown } | null> {
  if (method === "get" && path === "/api/v1/arbitration/force-majeure") {
    if (viewer !== "ARBITRATOR") return { status: 403, code: "FORBIDDEN" }
    const pending =
      mode === "empty"
        ? []
        : details
            .map((d) => d.forceMajeure)
            .filter(
              (fm): fm is NonNullable<Detail["forceMajeure"]> =>
                Boolean(fm) &&
                (fm!.status === "REPORTED" || fm!.status === "UNDER_REVIEW")
            )
            .sort((a, b) => Date.parse(a.claimedAt) - Date.parse(b.claimedAt))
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
    eventKnownOn?: string
    remainingQuantityKg?: number
    lateReason?: string | null
    evidenceFileIds?: string[]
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
      detail.milestone.status !== "IN_PROGRESS" &&
      detail.milestone.status !== "SELLER_WEIGHED"
    ) {
      return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
    }
    const claimsLeft =
      detail.forceMajeureClaimsLeft ??
      (detail.forceMajeure
        ? detail.forceMajeure.decision === "REJECTED" &&
          detail.forceMajeure.claimNumber < 2
          ? 1
          : 0
        : 2)
    if (claimsLeft <= 0) {
      return { status: 409, code: "FORCE_MAJEURE_CLAIM_LIMIT" }
    }
    const existingBreach = detail.breachCaseId
      ? breachCases.find((b) => b.breachCaseId === detail.breachCaseId)
      : undefined
    let heldBreachCaseId: string | null = null
    if (existingBreach && existingBreach.breachReasonCode !== "FORCE_MAJEURE") {
      const canHold =
        (existingBreach.breachReasonCode === "NON_DELIVERY" ||
          existingBreach.breachReasonCode === "FAILURE_TO_RECEIVE") &&
        isBreachPending(existingBreach) &&
        detail.settlement == null
      if (!canHold) {
        return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
      }
      heldBreachCaseId = existingBreach.breachCaseId
    }

    const eventKnownOn = payload.eventKnownOn ?? ""
    if (!/^\d{4}-\d{2}-\d{2}$/.test(eventKnownOn) || eventKnownOn > vietnamTodayYmd()) {
      return { status: 400, code: "VALIDATION_ERROR" }
    }
    const remainingKg = payload.remainingQuantityKg
    if (
      typeof remainingKg !== "number" ||
      !Number.isFinite(remainingKg) ||
      remainingKg < 0 ||
      remainingKg > detail.milestone.committedQuantity
    ) {
      return { status: 400, code: "VALIDATION_ERROR" }
    }
    const reportDeadline = addVietnamBusinessDays(
      eventKnownOn,
      contractTerms().forceMajeureReportWindowDays
    )
    const late = isVietnamDayPassed(reportDeadline)
    const lateReason = payload.lateReason ?? null
    if (late && (!lateReason || !lateReason.trim())) {
      return {
        status: 400,
        code: "VALIDATION_ERROR",
        message: `The report window closed on ${reportDeadline}; lateReason is required for a late claim`,
      }
    }
    const fileIds = payload.evidenceFileIds ?? []
    if (
      fileIds.length < 1 ||
      fileIds.length > 10 ||
      !fileIds.every((id) =>
        detail.evidence.some(
          (file) =>
            file.fileId === id &&
            file.status === "READY" &&
            file.uploadedByRole === "SELLER"
        )
      )
    ) {
      return { status: 409, code: "EVIDENCE_NOT_READY" }
    }
    const expected = await sha256Hex(
      consentContent({
        action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
        milestoneId: detail.milestone.milestoneId,
        eventKnownOn,
        remainingQuantityKg: remainingKg,
        lateReason,
        evidenceFileIds: fileIds,
      })
    )
    if (payload.consent?.presentedContentHash !== expected) {
      return { status: 409, code: "CONSENT_CONTENT_MISMATCH" }
    }

    const claimId = crypto.randomUUID()
    fmPreviousStatus.set(claimId, detail.milestone.status)
    const claimNumber = detail.forceMajeure ? 2 : 1
    detail.milestone.status = "FORCE_MAJEURE_PENDING_REVIEW"
    detail.forceMajeureClaimsLeft = Math.max(0, claimsLeft - 1)
    detail.forceMajeure = {
      forceMajeureClaimId: claimId,
      contractId,
      milestoneId: detail.milestone.milestoneId,
      milestoneIndex: detail.milestone.milestoneIndex,
      claimNumber,
      eventKnownOn,
      reportDeadline,
      late,
      lateReason: late ? lateReason!.trim() : null,
      remainingQuantityKg: remainingKg,
      committedQuantity: detail.milestone.committedQuantity,
      evidenceFileIds: fileIds,
      claimedAt: now,
      status: "REPORTED",
      decision: null,
      resolvedAt: null,
      contestStatus: "NOT_APPLICABLE",
      contestDeadline: null,
      heldBreachCaseId,
    }
    breachCases.push({
      breachCaseId: claimId,
      contractId,
      milestoneId: detail.milestone.milestoneId,
      requestedBy: "SELLER",
      allegedBreachingRole: null,
      breachReasonCode: "FORCE_MAJEURE",
      severity: "MATERIAL",
      evidenceFileIds: fileIds,
      status: "REPORTED",
      reportedAt: now,
      resolvedAt: null,
      resolvedBy: null,
      finalBreachingRole: null,
      decisionSource: null,
      contestStatus: "NOT_APPLICABLE",
      contestDeadline: null,
      computedResolution: null,
    })
    detail.breachCaseId = claimId
    return { status: 204 }
  }

  if (viewer !== "ARBITRATOR") return { status: 403, code: "FORBIDDEN" }
  const currentFm = detail.forceMajeure
  if (
    !currentFm ||
    (detail.milestone.status !== "FORCE_MAJEURE_PENDING_REVIEW" &&
      currentFm.status !== "REPORTED" &&
      currentFm.status !== "UNDER_REVIEW")
  ) {
    return { status: 409, code: "MILESTONE_ACTION_NOT_ALLOWED" }
  }
  const decision = payload.decision
  if (decision !== "APPROVED" && decision !== "REJECTED") {
    return { status: 400, code: "VALIDATION_FAILED" }
  }
  const expected = await sha256Hex(
    consentContent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId: detail.milestone.milestoneId,
      forceMajeureClaimId: currentFm.forceMajeureClaimId,
      decision,
    })
  )
  if (payload.consent?.presentedContentHash !== expected) {
    return { status: 409, code: "CONSENT_CONTENT_MISMATCH" }
  }

  const fmBreach = breachCases.find(
    (b) => b.breachCaseId === currentFm.forceMajeureClaimId
  )
  const isSecondDecision =
    currentFm.status === "UNDER_REVIEW" &&
    currentFm.contestStatus === "CONTESTED"
  if (
    isSecondDecision &&
    fmBreach?.resolvedBy &&
    fmBreach.resolvedBy === actorUserId
  ) {
    return { status: 409, code: "SAME_ARBITRATOR" }
  }

  const contestDeadline = new Date(Date.now() + 2 * 86_400_000).toISOString()
  const nextContestStatus = isSecondDecision ? "CONTESTED" : "OPEN"
  const nextContestDeadline = isSecondDecision
    ? currentFm.contestDeadline
    : contestDeadline

  detail.forceMajeure = {
    ...currentFm,
    status: "RESOLVED",
    decision,
    resolvedAt: now,
    contestStatus: nextContestStatus,
    contestDeadline: nextContestDeadline,
  }
  if (fmBreach) {
    fmBreach.status = "RESOLVED"
    fmBreach.resolvedAt = now
    fmBreach.resolvedBy = actorUserId
    fmBreach.decisionSource = "ARBITRATOR"
    fmBreach.finalBreachingRole = null
    fmBreach.allegedBreachingRole = decision === "APPROVED" ? "BUYER" : "SELLER"
    fmBreach.contestStatus = nextContestStatus
    fmBreach.contestDeadline = nextContestDeadline
  }

  detail.milestone.effectiveDeliveryDeadline = addVietnamBusinessDays(
    detail.milestone.effectiveDeliveryDeadline,
    1
  )
  const prevStatus =
    fmPreviousStatus.get(currentFm.forceMajeureClaimId) ??
    (detail.milestone.fundingStatus === "LOCKED" ? "IN_PROGRESS" : "CREATED")

  if (decision === "APPROVED") {
    detail.forceMajeureClaimsLeft = 0
    if (currentFm.remainingQuantityKg === 0) {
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
      detail.milestone.status = prevStatus
      detail.milestone.committedQuantity = currentFm.remainingQuantityKg
    }
  } else {
    detail.milestone.status = prevStatus
    if (currentFm.heldBreachCaseId) {
      const held = breachCases.find(
        (b) => b.breachCaseId === currentFm.heldBreachCaseId
      )
      if (held && held.status === "RESOLVED") {
        held.contestStatus = "OPEN"
        held.contestDeadline = contestDeadline
      }
    }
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

interface ReplacementState {
  statusOverride?: "REPLACEMENT_PENDING" | "SUPERSEDE_REFUND_PENDING" | "SUPERSEDED"
  supersededByContractId?: string
  proposal: ReplacementProposal | null
  used: ProposalsUsed
}

interface ReplacementDraft {
  contractId: string
  replacesContractId: string
  listingId: string
  status: "OFFERED" | "SIGNED" | "WITHDRAWN"
  terms: Record<string, unknown>
  signedContentHash: string
  signatures: Set<ParticipantRole>
  milestones: Milestone[]
}

const replacementStates = new Map<string, ReplacementState>()
const replacementDrafts = new Map<string, ReplacementDraft>()
const replacementOtp = new Map<
  string,
  { contractId: string; role: ParticipantRole; expiresAt: string }
>()
let hydratedMode: string | null = null

function storageKey(mode: string) {
  return `bf04.replacement.d99.${mode}`
}

function hydrateReplacement(mode: string, contractIds: string[]) {
  if (typeof window === "undefined" || hydratedMode === mode) return
  hydratedMode = mode
  const raw = window.sessionStorage.getItem(storageKey(mode))
  if (!raw) return
  try {
    const parsed = JSON.parse(raw) as {
      states?: [string, ReplacementState][]
      drafts?: (Omit<ReplacementDraft, "signatures"> & { signatures: ParticipantRole[] })[]
    }
    for (const [id, st] of parsed.states ?? []) {
      replacementStates.set(id, st)
    }
    for (const d of parsed.drafts ?? []) {
      replacementDrafts.set(d.contractId, {
        ...d,
        signatures: new Set(d.signatures),
      })
      if (!contractIds.includes(d.contractId)) {
        contractIds.push(d.contractId)
      }
    }
  } catch {
    // ignore corrupt dev session storage
  }
}

function persistReplacement(mode: string) {
  if (typeof window === "undefined") return
  window.sessionStorage.setItem(
    storageKey(mode),
    JSON.stringify({
      states: [...replacementStates.entries()],
      drafts: [...replacementDrafts.values()].map((d) => ({
        ...d,
        signatures: [...d.signatures],
      })),
    })
  )
}

function getReplacementState(contractId: string): ReplacementState {
  const existing = replacementStates.get(contractId)
  if (existing) return existing
  const fresh: ReplacementState = {
    proposal: null,
    used: { BUYER: 0, SELLER: 0 },
  }
  replacementStates.set(contractId, fresh)
  return fresh
}

export function replacementReadFields(mode: string, contractIds: string[], contractId: string) {
  hydrateReplacement(mode, contractIds)
  const state = getReplacementState(contractId)
  const proposal =
    state.proposal && Date.parse(state.proposal.expiresAt) > Date.now()
      ? state.proposal
      : null
  return {
    ...(state.statusOverride ? { statusOverride: state.statusOverride } : {}),
    ...(state.supersededByContractId
      ? { supersededByContractId: state.supersededByContractId }
      : {}),
    ...(proposal ? { replacementProposal: proposal } : {}),
    replacementProposalsUsed: state.used,
  }
}

export function getReplacementDraftResponse(contractId: string) {
  const draft = replacementDrafts.get(contractId)
  if (!draft) return null
  return {
    contractId: draft.contractId,
    listingId: draft.listingId,
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    status: draft.status,
    terms: draft.terms,
    signedContentHash: draft.signedContentHash,
    replacesContractId: draft.replacesContractId,
    milestones: draft.milestones,
  }
}

function buildDraftMilestones(terms: Record<string, unknown>): Milestone[] {
  const schedule = Array.isArray(terms.milestoneSchedule)
    ? terms.milestoneSchedule
    : []
  const agreedPrice =
    typeof terms.agreedPrice === "string" ? terms.agreedPrice : "95000.00"
  return schedule.map((raw, index) => {
    const item = (raw ?? {}) as Record<string, unknown>
    const expectedDeliveryDate =
      typeof item.expectedDeliveryDate === "string" && item.expectedDeliveryDate
        ? item.expectedDeliveryDate
        : "2027-01-15"
    const graceDays = typeof item.graceDays === "number" ? item.graceDays : 2
    return {
      milestoneId: crypto.randomUUID(),
      milestoneIndex:
        typeof item.milestoneIndex === "number" ? item.milestoneIndex : index + 1,
      status: "CREATED",
      fundingStatus: "NOT_REQUESTED",
      fundingScheduledDate: expectedDeliveryDate,
      committedQuantity:
        typeof item.committedQuantity === "number" ? item.committedQuantity : 1000,
      batchAmount: null,
      effectiveUnitPrice: agreedPrice,
      acceptedPriceAdjustment: null,
      expectedDeliveryDate,
      graceDays,
      fundingDelayBusinessDays: 0,
      effectiveDeliveryDeadline: expectedDeliveryDate,
    }
  })
}

function replacementBlockReason(
  contractId: string,
  details: Detail[],
  breachCases: BreachCase[]
): { code: string; message: string } | null {
  const contractDetails = details.filter((d) => d.contractId === contractId)
  const delivering = contractDetails.find(
    (d) =>
      BLOCKING_STATUSES.has(d.milestone.status) ||
      d.milestone.fundingStatus === "FUNDING_PENDING"
  )
  if (delivering) {
    return {
      code: "MILESTONE_DELIVERY_IN_PROGRESS",
      message: `Đợt ${delivering.milestone.milestoneIndex} đang giao, không thể thay thế hợp đồng.`,
    }
  }
  const openFm = contractDetails.find(
    (d) => d.milestone.status === "FORCE_MAJEURE_PENDING_REVIEW"
  )
  if (openFm) {
    return {
      code: "FORCE_MAJEURE_PENDING",
      message: `Đợt ${openFm.milestone.milestoneIndex} đang có yêu cầu bất khả kháng chờ xét.`,
    }
  }
  const openBreach = contractDetails.find((d) => {
    const b = breachCases.find((item) => item.breachCaseId === d.breachCaseId)
    return b != null && isBreachPending(b)
  })
  if (openBreach) {
    return {
      code: "BREACH_CASE_PENDING",
      message: `Đợt ${openBreach.milestone.milestoneIndex} đang có hồ sơ vi phạm chưa kết thúc.`,
    }
  }
  const termState = getState(contractId)
  if (termState.terminalDecision) {
    return {
      code: "CONTRACT_TERMINATING",
      message: "Hợp đồng đang chấm dứt, không thể thay thế.",
    }
  }
  if (
    termState.proposal &&
    Date.parse(termState.proposal.expiresAt) > Date.now()
  ) {
    return {
      code: "MUTUAL_TERMINATION_PROPOSAL_CONFLICT",
      message: "Hợp đồng đang có đề nghị chấm dứt theo thoả thuận mở.",
    }
  }
  return null
}

export async function handleReplacementMock(
  method: string,
  path: string,
  body: unknown,
  viewer: string,
  mode: string,
  contractIds: string[],
  details: Detail[],
  breachCases: BreachCase[]
): Promise<{ status: number; code?: string; message?: string; data?: unknown } | null> {
  hydrateReplacement(mode, contractIds)
  const m = path.match(
    /^\/api\/v1\/contracts\/([^/]+)\/(replacement\/propose|replacement\/confirm|sign\/initiate|sign\/verify|withdraw)$/
  )
  if (!m || method !== "post") return null
  const contractId = decodeURIComponent(m[1]!)
  const action = m[2]!

  if (viewer !== "BUYER" && viewer !== "SELLER") {
    return { status: 403, code: "FORBIDDEN" }
  }
  const role: ParticipantRole = viewer

  if (action === "replacement/propose" || action === "replacement/confirm") {
    if (!contractIds.includes(contractId)) {
      return { status: 404, code: "CONTRACT_NOT_FOUND" }
    }
    const rState = getReplacementState(contractId)
    if (rState.statusOverride) {
      return {
        status: 409,
        code: "CONTRACT_NOT_ACTIVE",
        message: "Hợp đồng đã chuyển sang trạng thái thay thế.",
      }
    }
    const blocked =
      mode === "delivery_conflict"
        ? {
            code: "MILESTONE_DELIVERY_IN_PROGRESS",
            message: "Đợt 1 đang giao, không thể thay thế hợp đồng.",
          }
        : replacementBlockReason(contractId, details, breachCases)
    if (blocked) {
      return { status: 409, ...blocked }
    }
    const now = new Date()
    const openProposal =
      rState.proposal && Date.parse(rState.proposal.expiresAt) > now.getTime()
        ? rState.proposal
        : null

    if (action === "replacement/propose") {
      if (openProposal) {
        return {
          status: 409,
          code: "REPLACEMENT_PROPOSAL_CONFLICT",
          message: "Đang có đề xuất thay thế hợp đồng mở.",
        }
      }
      if (rState.used[role] >= 3) {
        return {
          status: 409,
          code: "REPLACEMENT_PROPOSAL_LIMIT",
          message: "Bạn đã dùng hết 3 lượt đề xuất thay thế hợp đồng.",
        }
      }
      const req = (body ?? {}) as {
        listingId?: string
        terms?: Record<string, unknown>
      }
      if (!req.listingId || !req.terms) {
        return { status: 400, code: "VALIDATION_ERROR" }
      }
      const draftId = crypto.randomUUID()
      const termsJson = JSON.stringify(req.terms)
      const hash = await sha256Hex(`replacement:${draftId}:${termsJson}`)
      const draft: ReplacementDraft = {
        contractId: draftId,
        replacesContractId: contractId,
        listingId: req.listingId,
        status: "OFFERED",
        terms: req.terms,
        signedContentHash: hash,
        signatures: new Set(),
        milestones: buildDraftMilestones(req.terms),
      }
      replacementDrafts.set(draftId, draft)
      contractIds.push(draftId)
      rState.used = { ...rState.used, [role]: rState.used[role] + 1 }
      rState.proposal = {
        replacementContractId: draftId,
        proposedBy: role,
        proposedAt: now.toISOString(),
        expiresAt: new Date(now.getTime() + 3 * 86_400_000).toISOString(),
        confirmedAt: null,
      }
      persistReplacement(mode)
      return {
        status: 201,
        data: getReplacementDraftResponse(draftId),
      }
    }

    if (!openProposal || openProposal.proposedBy === role) {
      return {
        status: 409,
        code: "REPLACEMENT_PROPOSAL_CONFLICT",
        message: "Không có đề xuất thay thế hợp lệ để xác nhận.",
      }
    }
    rState.proposal = {
      ...openProposal,
      confirmedAt: now.toISOString(),
    }
    persistReplacement(mode)
    return { status: 204 }
  }

  const draft = replacementDrafts.get(contractId)
  if (!draft) return null

  if (action === "withdraw") {
    if (draft.status !== "OFFERED") {
      return { status: 409, code: "CONTRACT_NOT_WITHDRAWABLE" }
    }
    draft.status = "WITHDRAWN"
    const oldState = getReplacementState(draft.replacesContractId)
    if (oldState.proposal?.replacementContractId === draft.contractId) {
      oldState.proposal = null
    }
    persistReplacement(mode)
    return { status: 204 }
  }

  const oldState = getReplacementState(draft.replacesContractId)
  if (
    draft.status !== "OFFERED" ||
    oldState.proposal?.replacementContractId !== draft.contractId ||
    !oldState.proposal.confirmedAt ||
    Date.parse(oldState.proposal.expiresAt) <= Date.now()
  ) {
    return {
      status: 409,
      code: "CONTRACT_NOT_SIGNABLE",
      message: "Đề xuất thay thế chưa được bên kia đồng ý hoặc đã hết hạn.",
    }
  }

  if (action === "sign/initiate") {
    if (draft.signatures.has(role)) {
      return { status: 409, code: "CONTRACT_ALREADY_SIGNED_BY_ACTOR" }
    }
    const otpId = crypto.randomUUID()
    const expiresAt = new Date(Date.now() + 5 * 60_000).toISOString()
    replacementOtp.set(otpId, { contractId, role, expiresAt })
    return { status: 200, data: { otpId, expiresAt } }
  }

  const req = (body ?? {}) as { otpId?: string; otpCode?: string }
  const challenge = req.otpId ? replacementOtp.get(req.otpId) : undefined
  if (!challenge || challenge.contractId !== contractId) {
    return { status: 404, code: "OTP_CHALLENGE_NOT_FOUND" }
  }
  if (challenge.role !== role) {
    return { status: 403, code: "FORBIDDEN" }
  }
  if (req.otpCode !== "123456") {
    return { status: 400, code: "OTP_INVALID" }
  }
  if (draft.signatures.size === 1 && !draft.signatures.has(role)) {
    const blocked =
      mode === "delivery_conflict"
        ? {
            code: "MILESTONE_DELIVERY_IN_PROGRESS",
            message: "Đợt 1 đang giao, không thể thay thế hợp đồng.",
          }
        : replacementBlockReason(draft.replacesContractId, details, breachCases)
    if (blocked) {
      return { status: 409, ...blocked }
    }
  }
  replacementOtp.delete(req.otpId!)
  draft.signatures.add(role)
  if (draft.signatures.size === 2) {
    draft.status = "SIGNED"
    oldState.proposal = null
    oldState.statusOverride = "REPLACEMENT_PENDING"
    oldState.supersededByContractId = draft.contractId
  }
  persistReplacement(mode)
  return { status: 204 }
}
