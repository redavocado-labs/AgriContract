import type {
  DeadLetter,
  DeadLetterRoleMode,
} from "../types/dead-letter"

export interface DeadLetterAvailableActions {
  canReplay: boolean
  replayLabel: "Gửi lại" | "Đề xuất gửi lại"
  canPark: boolean
  canApprove: boolean
  canReject: boolean
  isSameActorBlocked: boolean
  isUnreadable: boolean
  statusHint: string | null
}

function sameActorId(
  viewerUserId: string | null | undefined,
  proposedBy: string | null | undefined
): boolean {
  if (!viewerUserId || !proposedBy) return false
  return viewerUserId.trim().toLowerCase() === proposedBy.trim().toLowerCase()
}

/**
 * Rule R-07: Single source of truth for dead-letter row actions.
 * Dual-role staff act strictly according to the route they have open (roleMode).
 */
export function getDeadLetterAvailableActions(
  item: Pick<
    DeadLetter,
    "status" | "eventId" | "approvalRequired" | "proposedBy"
  >,
  roleMode: DeadLetterRoleMode,
  viewerUserId?: string | null
): DeadLetterAvailableActions {
  const isUnreadable = !item.eventId || item.eventId.trim().length === 0
  const replayLabel = item.approvalRequired ? "Đề xuất gửi lại" : "Gửi lại"

  if (roleMode === "OPERATOR") {
    if (item.status === "OPEN") {
      return {
        canReplay: !isUnreadable,
        replayLabel,
        canPark: true,
        canApprove: false,
        canReject: false,
        isSameActorBlocked: false,
        isUnreadable,
        statusHint: isUnreadable
          ? "Không đọc được thông điệp nên chỉ có thể cất đi"
          : null,
      }
    }
    if (item.status === "PARKED") {
      return {
        canReplay: !isUnreadable,
        replayLabel,
        canPark: false,
        canApprove: false,
        canReject: false,
        isSameActorBlocked: false,
        isUnreadable,
        statusHint: isUnreadable
          ? "Không đọc được thông điệp nên không gửi lại được"
          : null,
      }
    }
    if (item.status === "PROPOSED") {
      return {
        canReplay: false,
        replayLabel,
        canPark: false,
        canApprove: false,
        canReject: false,
        isSameActorBlocked: false,
        isUnreadable,
        statusHint: "Chờ ADMIN duyệt",
      }
    }
    return {
      canReplay: false,
      replayLabel,
      canPark: false,
      canApprove: false,
      canReject: false,
      isSameActorBlocked: false,
      isUnreadable,
      statusHint: null,
    }
  }

  // roleMode === "ADMIN"
  if (item.status === "PROPOSED") {
    const blockedBySameActor = sameActorId(viewerUserId, item.proposedBy)
    if (blockedBySameActor) {
      return {
        canReplay: false,
        replayLabel,
        canPark: false,
        canApprove: false,
        canReject: false,
        isSameActorBlocked: true,
        isUnreadable,
        statusHint: "Người đề xuất không được tự duyệt đề xuất của mình.",
      }
    }
    return {
      canReplay: false,
      replayLabel,
      canPark: false,
      canApprove: true,
      canReject: true,
      isSameActorBlocked: false,
      isUnreadable,
      statusHint: null,
    }
  }

  return {
    canReplay: false,
    replayLabel,
    canPark: false,
    canApprove: false,
    canReject: false,
    isSameActorBlocked: false,
    isUnreadable,
    statusHint: isUnreadable
      ? "Không đọc được thông điệp nên không gửi lại được"
      : null,
  }
}
