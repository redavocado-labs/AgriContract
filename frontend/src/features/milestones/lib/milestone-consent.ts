/**
 * Milestone consent (milestone-escrow design §3.2.3, D84): the
 * presentedContentHash recipe the server recomputes, and which figure fills
 * which placeholder of the server's statement. The sentences themselves come
 * from the server (consent audit §2). Keep this the only place that knows
 * either.
 */
export type MilestoneConsentAction =
  | "DECLARE_SELLER_WEIGHT"
  | "RECORD_BUYER_RECEIPT"
  | "CONFIRM_CLEAN_RECEIPT"
  | "FLAG_MILESTONE_ISSUE"
  | "CONTEST_MILESTONE_FLAG"
  | "CLAIM_FORCE_MAJEURE_AS_SELLER"
  | "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR"

const STATEMENT_CODES: Record<MilestoneConsentAction, string> = {
  DECLARE_SELLER_WEIGHT: "DECLARE_SELLER_WEIGHT_AS_SELLER",
  RECORD_BUYER_RECEIPT: "RECORD_BUYER_RECEIPT_AS_BUYER",
  CONFIRM_CLEAN_RECEIPT: "CONFIRM_CLEAN_RECEIPT_AS_BUYER",
  FLAG_MILESTONE_ISSUE: "FLAG_MILESTONE_ISSUE_AS_BUYER",
  CONTEST_MILESTONE_FLAG: "CONTEST_MILESTONE_FLAG_AS_SELLER",
  CLAIM_FORCE_MAJEURE_AS_SELLER: "CLAIM_FORCE_MAJEURE_AS_SELLER",
  RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
}

export type IssueType = "QUANTITY" | "QUALITY"
export type ForceMajeureDecision = "APPROVED" | "REJECTED"

/** Placeholder rendering for the statement: Vietnamese grouping, up to 3 decimals. */
export function displayKg(value: number | string, maximumFractionDigits = 3) {
  const number = typeof value === "string" ? Number(value) : value
  return new Intl.NumberFormat("vi-VN", { maximumFractionDigits }).format(
    number
  )
}

const issueTypeInStatement = { QUANTITY: "khối lượng", QUALITY: "chất lượng" }

/** The server statement of a milestone action and the values of its placeholders. */
export function milestoneStatementOf(
  action: MilestoneConsentAction,
  values: {
    x?: number | string
    s?: number | string
    b?: number | string
    issueType?: IssueType
  } = {}
): { code: string; values: Record<string, string> } {
  const filled: Record<string, string> = {}
  if (values.x !== undefined) filled.X = displayKg(values.x)
  if (values.s !== undefined) filled.S = displayKg(values.s)
  if (values.b !== undefined) filled.B = displayKg(values.b)
  if (values.issueType)
    filled["khối lượng/chất lượng"] = issueTypeInStatement[values.issueType]
  return { code: STATEMENT_CODES[action], values: filled }
}

/**
 * kg with exactly 3 decimals ("9700.000"). A string from an input is kept
 * digit for digit, so no float rounding sneaks into the hash.
 */
export function kg3(value: number | string) {
  if (typeof value === "string") {
    const match = /^(\d+)(?:\.(\d{0,3}))?$/.exec(value.trim())
    if (!match) throw new Error("Khối lượng không hợp lệ.")
    return `${String(Number(match[1]))}.${(match[2] ?? "").padEnd(3, "0")}`
  }
  if (!Number.isFinite(value) || value < 0)
    throw new Error("Khối lượng không hợp lệ.")
  return value.toFixed(3)
}

const uuid = (value: string | null | undefined) => (value ?? "").toLowerCase()

type Parts =
  | {
      action: "DECLARE_SELLER_WEIGHT"
      milestoneId: string
      sellerDeclaredWeight: number | string
      sellerEvidenceFileId: string
      deliveryCertificateFileId: string | null
    }
  | {
      action: "RECORD_BUYER_RECEIPT"
      milestoneId: string
      buyerReceivedWeight: number | string
      buyerEvidenceFileId: string
      deliveryCertificateFileId: string | null
    }
  | {
      action: "CONFIRM_CLEAN_RECEIPT"
      milestoneId: string
      declarationNumber: number
      sellerDeclaredWeight: number | string
      buyerReceivedWeight: number | string
    }
  | {
      action: "FLAG_MILESTONE_ISSUE"
      milestoneId: string
      declarationNumber: number
      sellerDeclaredWeight: number | string
      buyerReceivedWeight: number | string
      issueType: IssueType
    }
  | {
      action: "CONTEST_MILESTONE_FLAG"
      milestoneId: string
      sellerDeclaredWeight: number | string
      buyerReceivedWeight: number | string
      issueType: IssueType
    }
  | {
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER"
      milestoneId: string
      eventKnownOn: string
      remainingQuantityKg: number | string
      lateReason?: string | null
      evidenceFileIds: string[]
    }
  | {
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR"
      milestoneId: string
      forceMajeureClaimId: string
      decision: ForceMajeureDecision
    }

/** The `ACTION|field|...` string of the §3.2.3 recipe table. */
export function consentContent(parts: Parts) {
  switch (parts.action) {
    case "DECLARE_SELLER_WEIGHT":
      return [
        parts.action,
        uuid(parts.milestoneId),
        kg3(parts.sellerDeclaredWeight),
        uuid(parts.sellerEvidenceFileId),
        uuid(parts.deliveryCertificateFileId),
      ].join("|")
    case "RECORD_BUYER_RECEIPT":
      return [
        parts.action,
        uuid(parts.milestoneId),
        kg3(parts.buyerReceivedWeight),
        uuid(parts.buyerEvidenceFileId),
        uuid(parts.deliveryCertificateFileId),
      ].join("|")
    case "CONFIRM_CLEAN_RECEIPT":
      return [
        parts.action,
        uuid(parts.milestoneId),
        String(parts.declarationNumber),
        kg3(parts.sellerDeclaredWeight),
        kg3(parts.buyerReceivedWeight),
      ].join("|")
    case "FLAG_MILESTONE_ISSUE":
      return [
        parts.action,
        uuid(parts.milestoneId),
        String(parts.declarationNumber),
        kg3(parts.sellerDeclaredWeight),
        kg3(parts.buyerReceivedWeight),
        parts.issueType,
      ].join("|")
    case "CONTEST_MILESTONE_FLAG":
      return [
        parts.action,
        uuid(parts.milestoneId),
        kg3(parts.sellerDeclaredWeight),
        kg3(parts.buyerReceivedWeight),
        parts.issueType,
      ].join("|")
    // PR issue 824: CLAIM_FORCE_MAJEURE|<milestoneId>|<eventKnownOn>|<remainingQuantityKg.3>|<lateReason or "">|<sorted evidenceFileIds>
    case "CLAIM_FORCE_MAJEURE_AS_SELLER":
      return [
        "CLAIM_FORCE_MAJEURE",
        uuid(parts.milestoneId),
        parts.eventKnownOn,
        kg3(parts.remainingQuantityKg),
        parts.lateReason ?? "",
        [...parts.evidenceFileIds].map(uuid).sort().join(","),
      ].join("|")
    // PR issue 824: RESOLVE_FORCE_MAJEURE|<milestoneId>|<forceMajeureClaimId>|<decision>
    case "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR":
      return [
        "RESOLVE_FORCE_MAJEURE",
        uuid(parts.milestoneId),
        uuid(parts.forceMajeureClaimId),
        parts.decision,
      ].join("|")
  }
}

export async function sha256Hex(text: string) {
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(text)
  )
  return Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, "0")
  ).join("")
}

/** ConsentInput for a milestone action; statementVersion is the version of the sentence shown. */
export async function milestoneConsent(parts: Parts, statementVersion: string) {
  return {
    statementVersion,
    presentedContentHash: await sha256Hex(consentContent(parts)),
  }
}
