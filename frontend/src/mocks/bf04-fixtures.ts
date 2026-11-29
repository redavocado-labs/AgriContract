import type { RemedyDecision } from "@/features/contracts/api/remedy"
import type {
  BreachCase,
  MilestoneDetail,
} from "@/features/milestones/api/milestones"

/**
 * Dev-only BF-04 fixtures, shaped exactly like golden-flow-api.yaml + docs PR
 * #552 (D84): ContractResponse, MilestoneDetailResponse, BreachCase(Page).
 * Loaded only when VITE_MOCK_API=bf04; never part of a production bundle.
 * Instants are relative to page load so every server deadline looks live.
 */
const now = Date.now()
const at = (minutes: number) => new Date(now + minutes * 60_000).toISOString()
const day = (days: number) => {
  const d = new Date(now + days * 86_400_000)
  return d.toISOString().slice(0, 10)
}

export const BUYER_ID = "b1a2c3d4-0000-4000-8000-00000000b001"
export const SELLER_ID = "5e11e000-0000-4000-8000-00000000c001"
export const ARBITRATOR_ID = "a7b17000-0000-4000-8000-00000000a001"
export const OPERATOR_ID = "0be7a700-0000-4000-8000-00000000d001"
export const CONTRACT_ID = "c0ffee00-2026-4142-8000-000000000142"
export const PENDING_CONTRACT_ID = "c0ffee90-2026-4142-8000-000000000190"
export const FINISHED_CONTRACT_ID = "c0ffee91-2026-4142-8000-000000000191"
export const BREACH_OPEN = "bc000000-0000-4000-8000-000000000091"
export const BREACH_WAITING = "bc000000-0000-4000-8000-000000000092"
export const BREACH_PROPOSAL = "bc000000-0000-4000-8000-000000000093"
export const CONTRACT_2_ID = "c0ffee38-2026-4138-8000-000000000138"
export const TERMINATION_CONTRACT_ID = "c0ffee05-2026-4142-8000-000000000242"
export const BREACH_SHORTFALL = "bc000000-0000-4000-8000-000000000240"
export const BREACH_FAILURE_TO_RECEIVE = "bc000000-0000-4000-8000-000000000241"

const mid = (n: number) =>
  `a1100000-0000-4000-8000-0000000000${String(n).padStart(2, "0")}`
const file = (n: number) =>
  `f11e0000-0000-4000-8000-0000000000${String(n).padStart(2, "0")}`
export const BREACH_1 = "bc000000-0000-4000-8000-000000000074"
export const BREACH_2 = "bc000000-0000-4000-8000-000000000071"

const price = "95000.00"
type Status =
  | "CREATED"
  | "IN_PROGRESS"
  | "SELLER_WEIGHED"
  | "BUYER_RECEIVED"
  | "AWAITING_SELLER_RESPONSE"
  | "CONTESTED"
  | "FORCE_MAJEURE_PENDING_REVIEW"
  | "SETTLED"

function summary(
  n: number,
  status: Status,
  extra: Record<string, unknown> = {}
) {
  const funded = status !== "CREATED"
  return {
    milestoneId: mid(n),
    milestoneIndex: n,
    status,
    fundingStatus: funded ? "LOCKED" : "FUNDING_FAILED",
    fundingScheduledDate: day(n * 3 - 30),
    committedQuantity: 10000,
    batchAmount: "950000000.00",
    effectiveUnitPrice: price,
    acceptedPriceAdjustment: null,
    expectedDeliveryDate: day(n * 3 - 20),
    graceDays: 2,
    fundingDelayBusinessDays: 0,
    effectiveDeliveryDeadline: day(n * 3 - 18),
    fundingFailureReason: null as string | null,
    fundingCure: null as {
      status: "RUNNING" | "PAUSED" | "BREACH_DECIDED"
      deadline: string | null
    } | null,
    ...extra,
  }
}

const evidence = (
  n: number,
  role: "BUYER" | "SELLER",
  minutes: number,
  status = "READY"
) => ({
  fileId: file(n),
  uploadedByRole: role,
  status,
  uploadedAt: at(minutes),
})
const declaration = (
  photo: number,
  weight: number,
  minutes: number,
  number = 1,
  extra: {
    deliveryCertificateFileId?: string | null
    buyerReceiveWindowClosesAt?: string | null
  } = {}
) => ({
  declarationNumber: number,
  sellerDeclaredWeight: weight,
  sellerEvidenceFileId: file(photo),
  deliveryCertificateFileId: extra.deliveryCertificateFileId ?? null,
  declaredAt: at(minutes),
  correctionWindowClosesAt: at(minutes + 60),
  ...(extra.buyerReceiveWindowClosesAt !== undefined
    ? { buyerReceiveWindowClosesAt: extra.buyerReceiveWindowClosesAt }
    : {}),
})
const receipt = (
  photo: number,
  weight: number,
  minutes: number,
  confirmIn: number
) => ({
  buyerReceivedWeight: weight,
  buyerEvidenceFileId: file(photo),
  deliveryCertificateFileId: null,
  receivedAt: at(minutes),
  confirmWindowClosesAt: at(confirmIn),
})

export type Detail = {
  contractId: string
  milestone: ReturnType<typeof summary>
  sellerDeclaration: ReturnType<typeof declaration> | null
  buyerReceipt: ReturnType<typeof receipt> | null
  flag: {
    issueType: "QUANTITY" | "QUALITY"
    flaggedAt: string
    sellerResponseWindowClosesAt: string
    contestedAt: string | null
    contestedBy: "SELLER" | "SYSTEM" | null
  } | null
  evidence: ReturnType<typeof evidence>[]
  settlement: {
    path: string
    billableQuantityKg: number | null
    sellerAmount: string
    buyerRefundAmount: string
    settledAt: string
  } | null
  breachCaseId: string | null
  disputeExit: MilestoneDetail["disputeExit"]
  remedyDecision: MilestoneDetail["remedyDecision"]
  forceMajeure?: MilestoneDetail["forceMajeure"]
  forceMajeureClaimsLeft?: number
}

/** One contract, one milestone per BF-04 state. */
export function initialDetails(): Detail[] {
  const base: Omit<Detail, "disputeExit" | "remedyDecision">[] = [
    {
      contractId: CONTRACT_ID,
      milestone: summary(1, "SETTLED"),
      sellerDeclaration: declaration(1, 9980, -60 * 24 * 12),
      buyerReceipt: receipt(2, 9900, -60 * 24 * 11, -60 * 24 * 8),
      flag: null,
      evidence: [
        evidence(1, "SELLER", -60 * 24 * 12),
        evidence(2, "BUYER", -60 * 24 * 11),
      ],
      settlement: {
        path: "CLEAN_CONFIRMED",
        billableQuantityKg: 9980,
        sellerAmount: "948100000.00",
        buyerRefundAmount: "1900000.00",
        settledAt: at(-60 * 24 * 10),
      },
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(2, "SETTLED"),
      sellerDeclaration: declaration(3, 9900, -60 * 24 * 9),
      buyerReceipt: receipt(4, 9420, -60 * 24 * 8, -60 * 24 * 6),
      flag: {
        issueType: "QUANTITY",
        flaggedAt: at(-60 * 24 * 8 + 120),
        sellerResponseWindowClosesAt: at(-60 * 24 * 6),
        contestedAt: at(-60 * 24 * 7),
        contestedBy: "SELLER",
      },
      evidence: [
        evidence(3, "SELLER", -60 * 24 * 9),
        evidence(4, "BUYER", -60 * 24 * 8),
      ],
      settlement: {
        path: "DISPUTE_RESOLVED",
        billableQuantityKg: 9650,
        sellerAmount: "916750000.00",
        buyerRefundAmount: "33250000.00",
        settledAt: at(-60 * 24 * 2),
      },
      breachCaseId: BREACH_2,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(3, "CONTESTED"),
      sellerDeclaration: declaration(5, 9700.5, -60 * 24 * 6),
      buyerReceipt: receipt(6, 9650.25, -60 * 24 * 5, -60 * 24 * 3),
      flag: {
        issueType: "QUALITY",
        flaggedAt: at(-60 * 24 * 5 + 90),
        sellerResponseWindowClosesAt: at(-60 * 24 * 3),
        contestedAt: at(-60 * 24 * 4),
        contestedBy: "SELLER",
      },
      evidence: [
        evidence(5, "SELLER", -60 * 24 * 6),
        evidence(6, "BUYER", -60 * 24 * 5),
      ],
      settlement: null,
      breachCaseId: BREACH_1,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(4, "AWAITING_SELLER_RESPONSE"),
      sellerDeclaration: declaration(7, 10020, -60 * 26),
      buyerReceipt: receipt(8, 9610, -60 * 20, 60 * 24 * 2),
      flag: {
        issueType: "QUANTITY",
        flaggedAt: at(-60 * 3),
        sellerResponseWindowClosesAt: at(60 * 30),
        contestedAt: null,
        contestedBy: null,
      },
      evidence: [
        evidence(7, "SELLER", -60 * 26),
        evidence(8, "BUYER", -60 * 20),
      ],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(5, "BUYER_RECEIVED"),
      sellerDeclaration: declaration(9, 9680, -60 * 30),
      buyerReceipt: receipt(10, 9550, -60 * 4, 60 * 24 * 2 + 60 * 5),
      flag: null,
      evidence: [
        evidence(9, "SELLER", -60 * 30),
        evidence(10, "BUYER", -60 * 4),
      ],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(6, "SELLER_WEIGHED"),
      sellerDeclaration: declaration(11, 9875.5, -18),
      buyerReceipt: null,
      flag: null,
      evidence: [evidence(11, "SELLER", -19)],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(7, "IN_PROGRESS", {
        effectiveDeliveryDeadline: day(6),
        expectedDeliveryDate: day(4),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_ID,
      milestone: summary(8, "CREATED", {
        batchAmount: "950000000.00",
        fundingScheduledDate: day(-1),
        expectedDeliveryDate: day(9),
        effectiveDeliveryDeadline: day(11),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(1, "CONTESTED"),
      sellerDeclaration: declaration(12, 5000, -60 * 24 * 7),
      buyerReceipt: receipt(13, 4710, -60 * 24 * 6, -60 * 24 * 4),
      flag: {
        issueType: "QUANTITY",
        flaggedAt: at(-60 * 24 * 6 + 60),
        sellerResponseWindowClosesAt: at(-60 * 24 * 4),
        contestedAt: at(-60 * 24 * 5),
        contestedBy: "SELLER",
      },
      evidence: [
        evidence(12, "SELLER", -60 * 24 * 7),
        evidence(13, "BUYER", -60 * 24 * 6),
      ],
      settlement: null,
      breachCaseId: "bc000000-0000-4000-8000-000000000069",
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(2, "SETTLED"),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: {
        path: "DISPUTE_RESOLVED",
        billableQuantityKg: 0,
        sellerAmount: "0.00",
        buyerRefundAmount: "950000000.00",
        settledAt: at(-60 * 24 * 1),
      },
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(3, "CREATED", {
        batchAmount: "950000000.00",
        fundingScheduledDate: day(-2),
        expectedDeliveryDate: day(10),
        effectiveDeliveryDeadline: day(12),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(4, "FORCE_MAJEURE_PENDING_REVIEW", {
        milestoneId: "a1200000-0000-4000-8000-000000000244",
        fundingStatus: "NOT_REQUESTED",
        batchAmount: null,
        fundingScheduledDate: day(5),
        expectedDeliveryDate: day(14),
        effectiveDeliveryDeadline: day(16),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [evidence(16, "SELLER", -60 * 5)],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(5, "IN_PROGRESS", {
        milestoneId: "a1200000-0000-4000-8000-000000000245",
        fundingScheduledDate: day(-6),
        expectedDeliveryDate: day(-3),
        effectiveDeliveryDeadline: day(-1),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(6, "SELLER_WEIGHED", {
        milestoneId: "a1200000-0000-4000-8000-000000000246",
        fundingScheduledDate: day(-9),
        expectedDeliveryDate: day(-6),
        effectiveDeliveryDeadline: day(-4),
      }),
      sellerDeclaration: declaration(17, 9950, -60 * 24 * 5, 1, {
        deliveryCertificateFileId: file(18),
        buyerReceiveWindowClosesAt: at(-60 * 4),
      }),
      buyerReceipt: null,
      flag: null,
      evidence: [
        evidence(17, "SELLER", -60 * 24 * 5),
        evidence(18, "SELLER", -60 * 24 * 5),
      ],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(7, "SETTLED", {
        milestoneId: "a1200000-0000-4000-8000-000000000247",
        fundingScheduledDate: day(-12),
        expectedDeliveryDate: day(-9),
        effectiveDeliveryDeadline: day(-7),
      }),
      sellerDeclaration: declaration(19, 9200, -60 * 24 * 4),
      buyerReceipt: receipt(20, 9200, -60 * 24 * 3, -60 * 24 * 1),
      flag: null,
      evidence: [
        evidence(19, "SELLER", -60 * 24 * 4),
        evidence(20, "BUYER", -60 * 24 * 3),
      ],
      settlement: {
        path: "CLEAN_CONFIRMED",
        billableQuantityKg: 9200,
        sellerAmount: "874000000.00",
        buyerRefundAmount: "76000000.00",
        settledAt: at(-60 * 24 * 1),
      },
      breachCaseId: BREACH_SHORTFALL,
    },
    {
      contractId: CONTRACT_2_ID,
      milestone: summary(8, "SELLER_WEIGHED", {
        milestoneId: "a1200000-0000-4000-8000-000000000248",
        fundingScheduledDate: day(-10),
        expectedDeliveryDate: day(-7),
        effectiveDeliveryDeadline: day(-5),
      }),
      sellerDeclaration: declaration(17, 9950, -60 * 24 * 6, 1, {
        deliveryCertificateFileId: file(18),
        buyerReceiveWindowClosesAt: at(-60 * 24 * 1),
      }),
      buyerReceipt: null,
      flag: null,
      evidence: [
        evidence(17, "SELLER", -60 * 24 * 6),
        evidence(18, "SELLER", -60 * 24 * 6),
      ],
      settlement: null,
      breachCaseId: BREACH_FAILURE_TO_RECEIVE,
    },
    {
      contractId: TERMINATION_CONTRACT_ID,
      milestone: summary(1, "SETTLED", {
        milestoneId: "a1100000-0000-4000-8000-000000000241",
      }),
      sellerDeclaration: declaration(14, 10000, -60 * 24 * 8),
      buyerReceipt: receipt(15, 10000, -60 * 24 * 7, -60 * 24 * 5),
      flag: null,
      evidence: [],
      settlement: {
        path: "CLEAN_CONFIRMED",
        billableQuantityKg: 10000,
        sellerAmount: "950000000.00",
        buyerRefundAmount: "0.00",
        settledAt: at(-60 * 24 * 6),
      },
      breachCaseId: null,
    },
    {
      contractId: TERMINATION_CONTRACT_ID,
      milestone: summary(2, "IN_PROGRESS", {
        milestoneId: "a1100000-0000-4000-8000-000000000242",
        expectedDeliveryDate: day(7),
        effectiveDeliveryDeadline: day(9),
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
    {
      contractId: TERMINATION_CONTRACT_ID,
      milestone: summary(3, "CREATED", {
        milestoneId: "a1100000-0000-4000-8000-000000000243",
        batchAmount: "950000000.00",
        fundingScheduledDate: day(-5),
        expectedDeliveryDate: day(12),
        effectiveDeliveryDeadline: day(14),
        fundingFailureReason: "INSUFFICIENT_BALANCE",
        fundingCure: {
          status: "BREACH_DECIDED",
          deadline: at(-60 * 6),
        },
      }),
      sellerDeclaration: null,
      buyerReceipt: null,
      flag: null,
      evidence: [],
      settlement: null,
      breachCaseId: null,
    },
  ]
  const rows: Detail[] = base.map((row) => ({
    ...row,
    disputeExit: null,
    remedyDecision: null,
  }))
  const decided = rows[2]!
  const waiting = rows[3]!
  rows.push(
    {
      ...decided,
      milestone: summary(9, "CONTESTED"),
      breachCaseId: BREACH_OPEN,
      remedyDecision: inspectionRemedy("PENDING_CONTEST"),
    },
    {
      ...waiting,
      milestone: summary(10, "CONTESTED"),
      flag: { ...waiting.flag!, contestedAt: at(-20), contestedBy: "SELLER" },
      breachCaseId: BREACH_WAITING,
      disputeExit: disputePositions(true),
    },
    {
      ...waiting,
      milestone: summary(11, "CONTESTED"),
      flag: { ...waiting.flag!, contestedAt: at(-20), contestedBy: "SELLER" },
      breachCaseId: BREACH_PROPOSAL,
      disputeExit: {
        ...disputePositions(true),
        openProposal: {
          proposedByRole: "SELLER",
          proposedAt: at(-10),
          agreedSellerEntitlementAmount: "925000000.00",
          agreedBuyerRefundAmount: "25000000.00",
        },
      },
    },
    ...[PENDING_CONTRACT_ID, FINISHED_CONTRACT_ID].map((contractId) => ({
      ...rows[0]!,
      contractId,
    }))
  )
  waiting.disputeExit = disputePositions(false)
  rows[1]!.remedyDecision = inspectionRemedy(
    "FINALIZED",
    "916750000.00",
    "33250000.00",
    false
  )
  const systemNonDelivery = rows.find(
    (row) => row.contractId === CONTRACT_2_ID && row.milestone.milestoneIndex === 2
  )
  if (systemNonDelivery) {
    systemNonDelivery.remedyDecision = {
      ...inspectionRemedy("FINALIZED", "0.00", "950000000.00", true),
      decisionSource: "SYSTEM",
      breachReasonCode: "NON_DELIVERY",
      qualityDisposition: null,
      inspectionFeeParty: null,
    }
  }
  const failedBuyerBalance = rows.find(
    (row) => row.contractId === CONTRACT_ID && row.milestone.milestoneIndex === 8
  )
  if (failedBuyerBalance) {
    failedBuyerBalance.milestone.fundingFailureReason = "INSUFFICIENT_BALANCE"
    failedBuyerBalance.milestone.fundingCure = {
      status: "RUNNING",
      deadline: at(60 * 24 * 2),
    }
  }
  const failedBank = rows.find(
    (row) => row.contractId === CONTRACT_2_ID && row.milestone.milestoneIndex === 3
  )
  if (failedBank) {
    failedBank.milestone.fundingFailureReason = "BANK_UNAVAILABLE"
    failedBank.milestone.fundingCure = {
      status: "PAUSED",
      deadline: null,
    }
  }
  const fmPending = rows.find(
    (row) => row.contractId === CONTRACT_2_ID && row.milestone.milestoneIndex === 4
  )
  if (fmPending) {
    fmPending.forceMajeure = {
      forceMajeureClaimId: "fa000000-0000-4000-8000-000000000244",
      contractId: CONTRACT_2_ID,
      milestoneId: fmPending.milestone.milestoneId,
      milestoneIndex: 4,
      claimNumber: 1,
      eventKnownOn: day(-6),
      reportDeadline: day(-2),
      late: true,
      lateReason:
        "Mất điện và mất sóng tại khu vực rẫy trong 4 ngày do bão lớn.",
      remainingQuantityKg: 4000,
      committedQuantity: 10000,
      evidenceFileIds: [file(16)],
      claimedAt: at(-60 * 5),
      status: "REPORTED",
      decision: null,
      resolvedAt: null,
      contestStatus: "NOT_APPLICABLE",
      contestDeadline: null,
      heldBreachCaseId: null,
    }
    fmPending.forceMajeureClaimsLeft = 1
    fmPending.breachCaseId = "fa000000-0000-4000-8000-000000000244"
  }
  return structuredClone(rows)
}

export function initialBreachCases(): BreachCase[] {
  const base = {
    requestedBy: "BUYER",
    allegedBreachingRole: "SELLER",
    severity: "MINOR",
    finalBreachingRole: null,
    decisionSource: null,
    status: "UNDER_REVIEW",
    resolvedAt: null,
    contestStatus: "NOT_APPLICABLE",
    contestDeadline: null,
  } as const
  const cases: BreachCase[] = [
    {
      ...base,
      breachCaseId: BREACH_1,
      contractId: CONTRACT_ID,
      milestoneId: mid(3),
      breachReasonCode: "QUALITY_BELOW_COMMITTED",
      evidenceFileIds: [file(6)],
      status: "REPORTED",
      reportedAt: at(-60 * 24 * 4),
      computedResolution: {
        inspectionReportId: "1e500000-0000-4000-8000-000000000015",
        issueType: "QUALITY",
        acceptedQuantityKg: 9640,
        qualityDisposition: "NON_CONFORMING",
        finalBreachingRole: "SELLER",
        decisionSource: "INSPECTOR_L1_5",
        sellerEntitlementAmount: "0.00",
        buyerRefundAmount: "950000000.00",
        prevailingRole: "BUYER",
      },
    },
    {
      ...base,
      breachCaseId: "bc000000-0000-4000-8000-000000000069",
      contractId: CONTRACT_2_ID,
      milestoneId: mid(1),
      breachReasonCode: "SHORTFALL",
      evidenceFileIds: [file(13)],
      reportedAt: at(-60 * 24 * 5),
      computedResolution: {
        inspectionReportId: "1e500000-0000-4000-8000-000000000016",
        issueType: "QUANTITY",
        acceptedQuantityKg: 4760,
        qualityDisposition: null,
        finalBreachingRole: null,
        decisionSource: "INSPECTOR_L1_5",
        sellerEntitlementAmount: "452200000.00",
        buyerRefundAmount: "497800000.00",
        prevailingRole: "BUYER",
      },
    },
    {
      ...base,
      breachCaseId: BREACH_2,
      contractId: CONTRACT_ID,
      milestoneId: mid(2),
      breachReasonCode: "SHORTFALL",
      evidenceFileIds: [file(4)],
      status: "RESOLVED",
      decisionSource: "INSPECTOR_L1_5",
      reportedAt: at(-60 * 24 * 7),
      resolvedAt: at(-60 * 24 * 2),
      computedResolution: {
        inspectionReportId: "1e500000-0000-4000-8000-000000000014",
        issueType: "QUANTITY",
        acceptedQuantityKg: 9650,
        qualityDisposition: null,
        finalBreachingRole: null,
        decisionSource: "INSPECTOR_L1_5",
        sellerEntitlementAmount: "916750000.00",
        buyerRefundAmount: "33250000.00",
        prevailingRole: "BUYER",
      },
    },
  ]
  cases.push(
    {
      ...cases[0]!,
      breachCaseId: BREACH_OPEN,
      milestoneId: mid(9),
      status: "RESOLVED",
      decisionSource: "INSPECTOR_L1_5",
      resolvedAt: at(-60),
      finalBreachingRole: "SELLER",
      contestStatus: "OPEN",
      contestDeadline: at(60 * 30),
    },
    ...[
      [BREACH_WAITING, 10],
      [BREACH_PROPOSAL, 11],
    ].map(([id, index]): BreachCase => ({
      ...base,
      breachCaseId: String(id),
      contractId: CONTRACT_ID,
      milestoneId: mid(Number(index)),
      breachReasonCode: "SHORTFALL",
      evidenceFileIds: [file(8)],
      reportedAt: at(-30),
      computedResolution: null,
    })),
    {
      ...base,
      breachCaseId: BREACH_SHORTFALL,
      contractId: CONTRACT_2_ID,
      milestoneId: "a1200000-0000-4000-8000-000000000247",
      requestedBy: "SYSTEM",
      allegedBreachingRole: "SELLER",
      breachReasonCode: "SHORTFALL",
      severity: "MATERIAL",
      evidenceFileIds: [],
      status: "REPORTED",
      reportedAt: at(-60 * 12),
      computedResolution: null,
    },
    {
      ...base,
      breachCaseId: BREACH_FAILURE_TO_RECEIVE,
      contractId: CONTRACT_2_ID,
      milestoneId: "a1200000-0000-4000-8000-000000000248",
      requestedBy: "SELLER",
      allegedBreachingRole: "BUYER",
      breachReasonCode: "FAILURE_TO_RECEIVE",
      severity: "MATERIAL",
      evidenceFileIds: [file(17), file(18)],
      status: "RESOLVED",
      reportedAt: at(-60 * 6),
      resolvedAt: at(-60 * 6),
      finalBreachingRole: "BUYER",
      decisionSource: "SYSTEM",
      contestStatus: "OPEN",
      contestDeadline: at(60 * 24 * 2),
      computedResolution: null,
    },
    {
      ...base,
      breachCaseId: "fa000000-0000-4000-8000-000000000244",
      contractId: CONTRACT_2_ID,
      milestoneId: "a1200000-0000-4000-8000-000000000244",
      requestedBy: "SELLER",
      allegedBreachingRole: null,
      breachReasonCode: "FORCE_MAJEURE",
      severity: "MATERIAL",
      evidenceFileIds: [file(16)],
      status: "REPORTED",
      reportedAt: at(-60 * 5),
      resolvedBy: null,
      computedResolution: null,
    }
  )
  return cases
}

export function disputePositions(settlementAllowed: boolean) {
  return {
    buyerPositionAmount: "912950000.00",
    buyerPositionRefundAmount: "37050000.00",
    sellerPositionAmount: "950000000.00",
    sellerPositionRefundAmount: "0.00",
    concedeAllowed: true,
    settlementAllowed,
    openProposal: null,
  }
}

export function inspectionRemedy(
  status: RemedyDecision["status"],
  seller = "0.00",
  buyer = "950000000.00",
  penalty = true
): RemedyDecision {
  return {
    remedyDecisionId: "87b8f263-c01b-480f-8df2-f04a829cea47",
    status,
    decisionSource: "INSPECTOR_L1_5",
    finalBreachingRole: penalty ? "SELLER" : null,
    breachReasonCode: penalty ? "QUALITY_BELOW_COMMITTED" : null,
    qualityDisposition: penalty ? "NON_CONFORMING" : null,
    penaltyAmount: penalty ? "57000000.00" : "0.00",
    penaltyDebtAmount: penalty ? "20000000.00" : "0.00",
    inspectionFeeParty: penalty ? "SELLER" : null,
    settledMilestoneCount: 2,
    createdAt: at(-60),
    finalizedAt: status === "FINALIZED" ? at(-30) : null,
    remedyLegs: [
      {
        remedyLegId: "a60de8b0-1d43-4533-8b42-e4c94ae780f6",
        remedyType: "PAYMENT_REFUND",
        fundType: "MILESTONE_PAYMENT",
        role: "BUYER",
        amount: buyer,
      },
      ...(seller !== "0.00"
        ? [
            {
              remedyLegId: "b60de8b0-1d43-4533-8b42-e4c94ae780f6",
              remedyType: "PAYMENT_SETTLEMENT",
              fundType: "MILESTONE_PAYMENT",
              role: "SELLER",
              amount: seller,
            } as const,
          ]
        : []),
      ...(penalty
        ? [
            {
              remedyLegId: "c60de8b0-1d43-4533-8b42-e4c94ae780f6",
              remedyType: "CONTRACTUAL_PENALTY",
              fundType: "SELLER_DEPOSIT",
              role: "BUYER",
              amount: "37000000.00",
            } as const,
          ]
        : []),
    ],
  }
}

export function terminalDecision(moneyCleared: boolean) {
  const decision: RemedyDecision = {
    ...inspectionRemedy("FINALIZED", "0.00", "0.00", false),
    decisionSource: "SYSTEM",
    remedyLegs: [
      {
        remedyLegId: "a60de8b0-1d43-4533-8b42-e4c94ae780f6",
        remedyType: "PAYMENT_REFUND",
        fundType: "BUYER_DEPOSIT",
        role: "BUYER",
        amount: "47500000.00",
      },
      {
        remedyLegId: "b60de8b0-1d43-4533-8b42-e4c94ae780f6",
        remedyType: "PAYMENT_SETTLEMENT",
        fundType: "SELLER_DEPOSIT",
        role: "SELLER",
        amount: "28500000.00",
      },
    ],
  }
  return {
    targetStatus: "SETTLED" as const,
    moneyCleared,
    remedyDecision: decision,
  }
}

export const milestoneIds = { mid, file }

export function contractTerms() {
  return {
    agreedPrice: price,
    currency: "VND",
    toleranceRate: 0.01,
    shortfallPenaltyThreshold: 0.05,
    buyerConfirmWindowDays: 3,
    forceMajeureReportWindowDays: 3,
    contractTemplateCode: "VN_COFFEE_B2B",
    contractTemplateVersion: "1.0",
    totalContractValue: "7600000000.00",
    level2InspectorOrg: "SGS Vietnam" as string | null,
  }
}
