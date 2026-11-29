import type { AppRole } from "@/shared/auth/auth-store"
import { BUYER_ID, OPERATOR_ID, SELLER_ID } from "./bf04-fixtures"

interface MockLock {
  lockEntryId: string
  userId: string
  penalizedRole: "BUYER" | "SELLER"
  lockedAt: string
  lockedUntil: string
  remedyDecisionId: string | null
  pendingActionId: string | null
}

interface MockPair {
  buyerId: string
  sellerId: string
  firstDetectedAt: string
  lastDetectedAt: string
  reviewDueAt: string
  contractCount: number
  pendingActionId: string | null
}

interface MockAction {
  actionId: string
  actionType: "UNLOCK_EARLY" | "CLEAR_ELEVATED_RISK"
  lockEntryId: string | null
  targetUserId: string | null
  buyerId: string | null
  sellerId: string | null
  reason: string
  proposedBy: string
  proposedAt: string
  status: "PROPOSED" | "APPROVED" | "REJECTED"
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
}

const locks: MockLock[] = [
  {
    lockEntryId: "77000000-0000-4000-8000-000000000001",
    userId: SELLER_ID,
    penalizedRole: "SELLER",
    lockedAt: "2026-11-20T04:00:00Z",
    lockedUntil: "2026-12-20T04:00:00Z",
    remedyDecisionId: "88000000-0000-4000-8000-000000000001",
    pendingActionId: null,
  },
]

const pairs: MockPair[] = [
  {
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    firstDetectedAt: "2026-10-01T02:00:00Z",
    lastDetectedAt: "2026-11-28T02:00:00Z",
    reviewDueAt: "2027-05-28T02:00:00Z",
    contractCount: 4,
    pendingActionId: null,
  },
]

const actions: MockAction[] = [
  {
    actionId: "99000000-0000-4000-8000-000000000001",
    actionType: "UNLOCK_EARLY",
    lockEntryId: "77000000-0000-4000-8000-000000000002",
    targetUserId: SELLER_ID,
    buyerId: null,
    sellerId: null,
    reason: "Bên bán đã hoàn tất khắc phục giao bù đợt tiếp theo.",
    proposedBy: OPERATOR_ID,
    proposedAt: "2026-11-29T07:00:00Z",
    status: "PROPOSED",
    decidedBy: null,
    decidedAt: null,
    decisionNote: null,
  },
]

function err(status: number, code: string, path: string) {
  return {
    status,
    data: {
      timestamp: new Date().toISOString(),
      status,
      error: code,
      code,
      message: code,
      path,
      traceId: "mock-trace",
    },
  }
}

export function handleReputationMock(
  method: string,
  path: string,
  params: Record<string, unknown>,
  body: unknown,
  viewer: AppRole,
  viewerId: string
): { status: number; data?: unknown } | null {
  if (!path.startsWith("/api/v1/admin/reputation/")) return null

  const staff = viewer === "OPERATOR" || viewer === "ARBITRATOR"
  if (!staff) return err(403, "FORBIDDEN", path)

  const page = Number(params.page ?? 0)
  const size = Number(params.size ?? 20)

  if (method === "get" && path === "/api/v1/admin/reputation/locks") {
    const userId = typeof params.userId === "string" ? params.userId.trim() : ""
    const filtered = userId
      ? locks.filter((l) => l.userId === userId)
      : locks
    return {
      status: 200,
      data: {
        content: filtered.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: filtered.length,
      },
    }
  }

  if (method === "get" && path === "/api/v1/admin/reputation/elevated-risk-pairs") {
    return {
      status: 200,
      data: {
        content: pairs.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: pairs.length,
      },
    }
  }

  if (method === "get" && path === "/api/v1/admin/reputation/actions") {
    const statusFilter = params.status as string | undefined
    const mine = params.mine === true || params.mine === "true"
    const filtered = actions.filter((a) => {
      if (statusFilter && a.status !== statusFilter) return false
      if (mine && a.proposedBy !== viewerId) return false
      return true
    })
    return {
      status: 200,
      data: {
        content: filtered.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: filtered.length,
      },
    }
  }

  if (method === "post" && path === "/api/v1/admin/reputation/actions/propose") {
    if (viewer !== "OPERATOR") return err(403, "FORBIDDEN", path)
    const payload = (body ?? {}) as {
      actionType?: "UNLOCK_EARLY" | "CLEAR_ELEVATED_RISK"
      lockEntryId?: string
      buyerId?: string
      sellerId?: string
      reason?: string
    }
    if (!payload.reason?.trim()) return err(400, "VALIDATION_ERROR", path)

    if (payload.actionType === "UNLOCK_EARLY") {
      const lock = locks.find((l) => l.lockEntryId === payload.lockEntryId)
      if (!lock) return err(404, "LOCK_NOT_FOUND", path)
      if (lock.pendingActionId) return err(409, "ACTION_ALREADY_PENDING", path)
      const created: MockAction = {
        actionId: crypto.randomUUID(),
        actionType: "UNLOCK_EARLY",
        lockEntryId: lock.lockEntryId,
        targetUserId: lock.userId,
        buyerId: null,
        sellerId: null,
        reason: payload.reason.trim(),
        proposedBy: viewerId,
        proposedAt: new Date().toISOString(),
        status: "PROPOSED",
        decidedBy: null,
        decidedAt: null,
        decisionNote: null,
      }
      lock.pendingActionId = created.actionId
      actions.unshift(created)
      return { status: 201, data: created }
    }

    if (payload.actionType === "CLEAR_ELEVATED_RISK") {
      const pair = pairs.find(
        (p) => p.buyerId === payload.buyerId && p.sellerId === payload.sellerId
      )
      if (!pair) return err(404, "PAIR_NOT_FOUND", path)
      if (pair.pendingActionId) return err(409, "ACTION_ALREADY_PENDING", path)
      const created: MockAction = {
        actionId: crypto.randomUUID(),
        actionType: "CLEAR_ELEVATED_RISK",
        lockEntryId: null,
        targetUserId: null,
        buyerId: pair.buyerId,
        sellerId: pair.sellerId,
        reason: payload.reason.trim(),
        proposedBy: viewerId,
        proposedAt: new Date().toISOString(),
        status: "PROPOSED",
        decidedBy: null,
        decidedAt: null,
        decisionNote: null,
      }
      pair.pendingActionId = created.actionId
      actions.unshift(created)
      return { status: 201, data: created }
    }

    return err(400, "VALIDATION_ERROR", path)
  }

  const decisionMatch = path.match(/^\/api\/v1\/admin\/reputation\/actions\/([^/]+)\/(approve|reject)$/)
  if (method === "post" && decisionMatch) {
    if (viewer !== "ARBITRATOR") return err(403, "FORBIDDEN", path)
    const action = actions.find((a) => a.actionId === decisionMatch[1])
    if (!action) return err(404, "ACTION_NOT_FOUND", path)
    if (action.proposedBy === viewerId) return err(403, "SELF_DECISION_FORBIDDEN", path)
    if (action.status !== "PROPOSED") return err(409, "ACTION_NOT_PROPOSED", path)
    const payload = (body ?? {}) as { note?: string }
    if (!payload.note?.trim()) return err(400, "VALIDATION_ERROR", path)

    action.status = decisionMatch[2] === "approve" ? "APPROVED" : "REJECTED"
    action.decidedBy = viewerId
    action.decidedAt = new Date().toISOString()
    action.decisionNote = payload.note.trim()

    if (action.actionType === "UNLOCK_EARLY" && action.lockEntryId) {
      const idx = locks.findIndex((l) => l.lockEntryId === action.lockEntryId)
      if (idx !== -1) {
        if (decisionMatch[2] === "approve") locks.splice(idx, 1)
        else locks[idx]!.pendingActionId = null
      }
    }
    if (action.actionType === "CLEAR_ELEVATED_RISK") {
      const idx = pairs.findIndex(
        (p) => p.buyerId === action.buyerId && p.sellerId === action.sellerId
      )
      if (idx !== -1) {
        if (decisionMatch[2] === "approve") pairs.splice(idx, 1)
        else pairs[idx]!.pendingActionId = null
      }
    }
    return { status: 204 }
  }

  return null
}
