import type {
  MilestoneStatus,
  ParticipantRole,
} from "@/features/contracts"
import type { BreachCase } from "../api/milestones"

export type ContestTier = "LEVEL_1_5" | "LEVEL_2"

export function usesInspectionContest(
  breach: Pick<BreachCase, "decisionSource">
): boolean {
  return (
    breach.decisionSource === "INSPECTOR_L1_5" ||
    breach.decisionSource === "INSPECTOR_L2"
  )
}

export function contestAction(
  breach: Pick<
    BreachCase,
    | "milestoneId"
    | "status"
    | "contestStatus"
    | "contestDeadline"
    | "finalBreachingRole"
    | "decisionSource"
  >,
  milestoneStatus: MilestoneStatus,
  role: ParticipantRole,
  now = Date.now()
) {
  if (
    !breach.milestoneId ||
    breach.status !== "RESOLVED" ||
    breach.finalBreachingRole !== role ||
    breach.decisionSource === "MUTUAL"
  )
    return null
  const inspection = usesInspectionContest(breach)
  if (inspection) {
    if (milestoneStatus === "SETTLED" || milestoneStatus !== "CONTESTED")
      return null
    if (breach.contestStatus === "CONTESTED") return "evidence"
  }
  return breach.contestStatus === "OPEN" &&
    breach.contestDeadline &&
    Date.parse(breach.contestDeadline) > now
    ? "contest"
    : null
}

/**
 * D114: Level 2 is offered only when the contract names level2InspectorOrg
 * and the contested decision came from a Level 1.5 report.
 */
export function canOfferLevel2Contest(
  breach: Pick<BreachCase, "decisionSource">,
  level2InspectorOrg?: string | null
): boolean {
  return (
    Boolean(level2InspectorOrg?.trim()) &&
    breach.decisionSource === "INSPECTOR_L1_5"
  )
}

export function canSubmitContest(params: {
  action: "contest" | "evidence"
  reason: string
  selectedEvidenceCount: number
  tier?: ContestTier
  level2CostAcknowledged: boolean
  uploadPending: boolean
  hasUnreadyPendingItem: boolean
}): boolean {
  if (params.uploadPending || params.hasUnreadyPendingItem) return false
  if (params.action === "evidence") return params.selectedEvidenceCount > 0
  if (!params.reason.trim()) return false
  if (params.tier === "LEVEL_2" && !params.level2CostAcknowledged) return false
  return true
}

export function buildContestPayload(params: {
  reason: string
  evidenceFileIds: string[]
  tier?: ContestTier
  level2CostAcknowledged: boolean
}) {
  return {
    reason: params.reason.trim(),
    evidenceFileIds: params.evidenceFileIds,
    ...(params.tier ? { tier: params.tier } : {}),
    ...(params.tier === "LEVEL_2"
      ? { level2CostAcknowledged: params.level2CostAcknowledged }
      : {}),
  }
}

export function contestTierBannerLabel(
  tier?: ContestTier | null,
  org?: string | null
): string {
  if (tier === "LEVEL_2") {
    return org?.trim()
      ? `Đang giám định cấp 2 – ${org.trim()}`
      : "Đang giám định cấp 2"
  }
  return "Đang giám định lại cấp 1.5"
}
