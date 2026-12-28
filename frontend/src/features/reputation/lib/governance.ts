import type {
  ReputationAction,
  ReputationActionStatus,
  ReputationActionType,
} from "../api/governance"

export const ACTION_TYPE_LABEL: Record<ReputationActionType, string> = {
  UNLOCK_EARLY: "Gỡ khoá uy tín sớm",
  CLEAR_ELEVATED_RISK: "Gỡ cờ rủi ro",
}

export const ACTION_STATUS_META: Record<
  ReputationActionStatus,
  { label: string; variant: "warning" | "success" | "danger" }
> = {
  PROPOSED: { label: "Chờ duyệt", variant: "warning" },
  APPROVED: { label: "Đã duyệt", variant: "success" },
  REJECTED: { label: "Đã từ chối", variant: "danger" },
}

export function formatActionTarget(action: ReputationAction): string {
  if (action.actionType === "UNLOCK_EARLY") {
    const user = action.targetUserId?.slice(0, 8) ?? "—"
    const lock = action.lockEntryId ? ` · khoá ${action.lockEntryId.slice(0, 8)}` : ""
    return `Người dùng ${user}${lock}`
  }
  return `Bên mua ${action.buyerId?.slice(0, 8) ?? "—"} / Bên bán ${action.sellerId?.slice(0, 8) ?? "—"}`
}

export function hasPendingProposal(item: {
  pendingActionId: string | null
}): boolean {
  return item.pendingActionId !== null
}

export function isOwnProposal(
  action: Pick<ReputationAction, "proposedBy">,
  currentUserId: string | null | undefined
): boolean {
  return Boolean(currentUserId && action.proposedBy === currentUserId)
}

export function computeTotalPages(
  totalElements: number,
  size: number
): number {
  if (size <= 0) return 1
  return Math.max(1, Math.ceil(totalElements / size))
}
