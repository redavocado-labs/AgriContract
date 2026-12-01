import type { MilestoneDetail } from "../api/milestones"

export type MilestoneViewerRole =
  | "BUYER"
  | "SELLER"
  | "ARBITRATOR"
  | "OPERATOR"
  | null

export interface MilestoneAvailableActions {
  canSellerWeigh: boolean
  canSellerCorrectWeight: boolean
  canBuyerRecordReceipt: boolean
  canBuyerConfirmOrFlag: boolean
  canSellerRespondToFlag: boolean
  canAccessDisputeExit: boolean
  isWaitingOnOther: boolean
}

/**
 * Single source of truth for milestone-level viewer actions (rule R-07).
 * When the backend ships `availableActions`, only this function's body changes.
 */
export function getMilestoneAvailableActions(
  detail: MilestoneDetail,
  viewer: MilestoneViewerRole
): MilestoneAvailableActions {
  const status = detail.milestone.status
  const canSellerWeigh = viewer === "SELLER" && status === "IN_PROGRESS"
  const canSellerCorrectWeight =
    viewer === "SELLER" && status === "SELLER_WEIGHED"
  const canBuyerRecordReceipt =
    viewer === "BUYER" && status === "SELLER_WEIGHED"
  const canBuyerConfirmOrFlag =
    viewer === "BUYER" && status === "BUYER_RECEIVED"
  const canSellerRespondToFlag =
    viewer === "SELLER" && status === "AWAITING_SELLER_RESPONSE"
  const canAccessDisputeExit =
    (viewer === "BUYER" || viewer === "SELLER") && status === "CONTESTED"

  const anyPartyAction =
    canSellerWeigh ||
    canSellerCorrectWeight ||
    canBuyerRecordReceipt ||
    canBuyerConfirmOrFlag ||
    canSellerRespondToFlag ||
    canAccessDisputeExit

  return {
    canSellerWeigh,
    canSellerCorrectWeight,
    canBuyerRecordReceipt,
    canBuyerConfirmOrFlag,
    canSellerRespondToFlag,
    canAccessDisputeExit,
    isWaitingOnOther: !anyPartyAction && status !== "SETTLED",
  }
}
