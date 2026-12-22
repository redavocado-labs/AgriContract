import type { MyOrganization, OrgMember, OrgReview } from "../api/organizations"

export interface OrgAvailableActions {
  canManageMembers: boolean
  canGrantAdministerOnInvite: boolean
  hasActiveSigners: boolean
}

export interface MemberRowActions {
  canToggleTrade: boolean
  canRevokeAuthorization: boolean
  canRemove: boolean
}

export interface OrgReviewActions {
  canPropose: boolean
  canApprove: boolean
  blockedSameOperator: boolean
}

/** Rule R-07 + D132 + D138: organization permission rules. */
export function getOrgAvailableActions(org: MyOrganization): OrgAvailableActions {
  const canManage =
    org.isLegalRepresentative || org.myPermissions.includes("ADMINISTER")
  return {
    canManageMembers: canManage,
    canGrantAdministerOnInvite: org.isLegalRepresentative,
    hasActiveSigners: org.signersInEffect > 0,
  }
}

export function getMemberRowActions(
  org: MyOrganization,
  member: OrgMember,
  viewerUserId: string | undefined
): MemberRowActions {
  const canManage =
    org.isLegalRepresentative || org.myPermissions.includes("ADMINISTER")
  if (!canManage || member.isLegalRepresentative) {
    return { canToggleTrade: false, canRevokeAuthorization: false, canRemove: false }
  }
  const isSelf = Boolean(viewerUserId && member.userId === viewerUserId)
  return {
    canToggleTrade: !member.suspended,
    canRevokeAuthorization:
      member.permissions.includes("SIGN") ||
      member.permissions.includes("ADMINISTER") ||
      Boolean(member.authorizationExpiresAt),
    canRemove: !isSelf,
  }
}

/**
 * Checks whether an organization review carries any source mismatch signal
 * requiring an explicit `overrideReason` when the checker approves (golden-flow-api.yaml).
 */
export function hasOrganizationReviewSourceMismatch(review: OrgReview): boolean {
  const hasCheckMismatch = Boolean(
    review.proposal?.checks.some((check) => check.result === "MISMATCH")
  )
  const hasRepresentativeMismatch = review.anomalySignals.includes(
    "REPRESENTATIVE_MISMATCH"
  )
  const hasTaxMismatch =
    review.taxVerification?.taxStatus === "INVALID" ||
    review.taxVerification?.taxStatus === "INACTIVE"
  const hasBankHolderMismatch =
    review.submission?.accountHolderMatchesLegalName === false
  return (
    hasCheckMismatch ||
    hasRepresentativeMismatch ||
    hasTaxMismatch ||
    hasBankHolderMismatch
  )
}

/** Rule D132: 2-Operator maker-checker (checker must be different from maker). */
export function getOrgReviewActions(
  review: OrgReview,
  operatorUserId: string | undefined
): OrgReviewActions {
  const canPropose =
    review.stage === "WAITING_MAKER" || review.stage === "ENHANCED_REVIEW"
  const isWaitingChecker = review.stage === "WAITING_CHECKER"
  const sameAsMaker = Boolean(
    operatorUserId && review.makerOperatorId === operatorUserId
  )
  return {
    canPropose,
    canApprove: isWaitingChecker && !sameAsMaker,
    blockedSameOperator: isWaitingChecker && sameAsMaker,
  }
}
