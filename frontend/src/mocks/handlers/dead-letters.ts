import { http, HttpResponse } from "msw"
import type { DeadLetter, DlqService } from "@/features/dead-letters"
import { useAuthStore } from "@/shared/auth/auth-store"
import { OPERATOR_ID } from "../fixtures/bf04"
import { ADMIN_SELF_ID } from "./staff"

type DeadLetterStore = Record<DlqService, DeadLetter[]>

function initialDeadLetters(): DeadLetterStore {
  return {
    contract: [
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000001",
        queue: "agricontract.contract.offer",
        originalRoutingKey: "contract.offer.submitted",
        eventId: "e1000000-0000-4000-8000-000000000001",
        eventType: "contract.offer.submitted",
        correlationId: "c1000000-0000-4000-8000-000000000001",
        occurredAt: "2027-01-02T07:10:00Z",
        status: "OPEN",
        approvalRequired: false,
        failureCount: 3,
        firstFailedAt: "2027-01-02T07:11:00Z",
        lastFailedAt: "2027-01-02T09:45:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason: null,
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000002",
        queue: "agricontract.contract.deposit.locked",
        originalRoutingKey: "escrow.deposit_locked",
        eventId: "e1000000-0000-4000-8000-000000000002",
        eventType: "escrow.deposit_locked",
        correlationId: "c1000000-0000-4000-8000-000000000002",
        occurredAt: "2027-01-02T08:00:00Z",
        status: "OPEN",
        approvalRequired: true,
        failureCount: 2,
        firstFailedAt: "2027-01-02T08:01:00Z",
        lastFailedAt: "2027-01-02T09:30:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason: null,
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000003",
        queue: "agricontract.contract.inbound",
        originalRoutingKey: "contract.unknown",
        eventId: null,
        eventType: null,
        correlationId: null,
        occurredAt: null,
        status: "OPEN",
        approvalRequired: false,
        failureCount: 1,
        firstFailedAt: "2027-01-02T08:30:00Z",
        lastFailedAt: "2027-01-02T08:30:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason: null,
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000004",
        queue: "agricontract.contract.remedy",
        originalRoutingKey: "remedy.finalized",
        eventId: "e1000000-0000-4000-8000-000000000004",
        eventType: "remedy.finalized",
        correlationId: "c1000000-0000-4000-8000-000000000004",
        occurredAt: "2027-01-02T06:15:00Z",
        status: "PROPOSED",
        approvalRequired: true,
        failureCount: 4,
        firstFailedAt: "2027-01-02T06:16:00Z",
        lastFailedAt: "2027-01-02T09:20:00Z",
        proposedBy: OPERATOR_ID,
        proposedAt: "2027-01-02T09:25:00Z",
        lastReason:
          "Đã khắc phục lỗi kết nối cơ sở dữ liệu, đề xuất gửi lại sự kiện chế tài.",
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000005",
        queue: "agricontract.contract.settlement",
        originalRoutingKey: "escrow.settlement.completed",
        eventId: "e1000000-0000-4000-8000-000000000005",
        eventType: "escrow.settlement.completed",
        correlationId: "c1000000-0000-4000-8000-000000000005",
        occurredAt: "2027-01-02T05:40:00Z",
        status: "PROPOSED",
        approvalRequired: true,
        failureCount: 2,
        firstFailedAt: "2027-01-02T05:42:00Z",
        lastFailedAt: "2027-01-02T09:10:00Z",
        proposedBy: ADMIN_SELF_ID,
        proposedAt: "2027-01-02T09:15:00Z",
        lastReason:
          "Đối chiếu sổ cái hoàn tất, đề xuất gửi lại lệnh tất toán đợt giao.",
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000006",
        queue: "agricontract.contract.reminders",
        originalRoutingKey: "contract.reminder.due",
        eventId: "e1000000-0000-4000-8000-000000000006",
        eventType: "contract.reminder.due",
        correlationId: "c1000000-0000-4000-8000-000000000006",
        occurredAt: "2027-01-01T10:00:00Z",
        status: "PARKED",
        approvalRequired: false,
        failureCount: 5,
        firstFailedAt: "2027-01-01T10:05:00Z",
        lastFailedAt: "2027-01-01T14:00:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason:
          "Hợp đồng đã kết thúc nên không cần xử lý lại thông điệp nhắc hạn.",
      },
      {
        deadLetterId: "d1000000-0000-4000-8000-000000000007",
        queue: "agricontract.contract.activation",
        originalRoutingKey: "contract.activation.confirmed",
        eventId: "e1000000-0000-4000-8000-000000000007",
        eventType: "contract.activation.confirmed",
        correlationId: "c1000000-0000-4000-8000-000000000007",
        occurredAt: "2027-01-01T08:00:00Z",
        status: "REPLAYED",
        approvalRequired: true,
        failureCount: 2,
        firstFailedAt: "2027-01-01T08:02:00Z",
        lastFailedAt: "2027-01-01T08:40:00Z",
        proposedBy: OPERATOR_ID,
        proposedAt: "2027-01-01T08:50:00Z",
        lastReason:
          "Đã kiểm tra giao dịch cọc ở ngân hàng và duyệt gửi lại thành công.",
      },
    ],
    escrow: [
      {
        deadLetterId: "d2000000-0000-4000-8000-000000000001",
        queue: "agricontract.escrow.remedy.finalized",
        originalRoutingKey: "remedy.finalized",
        eventId: "e2000000-0000-4000-8000-000000000001",
        eventType: "remedy.finalized",
        correlationId: "c2000000-0000-4000-8000-000000000001",
        occurredAt: "2027-01-02T07:00:00Z",
        status: "OPEN",
        approvalRequired: true,
        failureCount: 3,
        firstFailedAt: "2027-01-02T07:01:00Z",
        lastFailedAt: "2027-01-02T09:00:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason: null,
      },
      {
        deadLetterId: "d2000000-0000-4000-8000-000000000002",
        queue: "agricontract.escrow.deposit.lock",
        originalRoutingKey: "contract.signed",
        eventId: "e2000000-0000-4000-8000-000000000002",
        eventType: "contract.signed",
        correlationId: "c2000000-0000-4000-8000-000000000002",
        occurredAt: "2027-01-02T06:00:00Z",
        status: "PROPOSED",
        approvalRequired: true,
        failureCount: 2,
        firstFailedAt: "2027-01-02T06:02:00Z",
        lastFailedAt: "2027-01-02T08:15:00Z",
        proposedBy: OPERATOR_ID,
        proposedAt: "2027-01-02T08:30:00Z",
        lastReason: "Hệ thống ngân hàng đã hoạt động lại, đề xuất gửi lại.",
      },
    ],
    bank: [
      {
        deadLetterId: "d3000000-0000-4000-8000-000000000001",
        queue: "agricontract.bank.security.lock",
        originalRoutingKey: "bank.large_transaction_flagged",
        eventId: "e3000000-0000-4000-8000-000000000001",
        eventType: "bank.large_transaction_flagged",
        correlationId: "c3000000-0000-4000-8000-000000000001",
        occurredAt: "2027-01-02T04:10:00Z",
        status: "PROPOSED",
        approvalRequired: true,
        failureCount: 1,
        firstFailedAt: "2027-01-02T04:12:00Z",
        lastFailedAt: "2027-01-02T04:12:00Z",
        proposedBy: OPERATOR_ID,
        proposedAt: "2027-01-02T05:00:00Z",
        lastReason: "Cần gửi lại cảnh báo giao dịch lớn sau khi khôi phục kết nối.",
      },
    ],
    audit: [],
    user: [],
    product: [],
    rfq: [],
    notification: [
      {
        deadLetterId: "d4000000-0000-4000-8000-000000000001",
        queue: "agricontract.notification.email",
        originalRoutingKey: "contract.offer.submitted",
        eventId: "e4000000-0000-4000-8000-000000000001",
        eventType: "contract.offer.submitted",
        correlationId: "c4000000-0000-4000-8000-000000000001",
        occurredAt: "2027-01-02T08:00:00Z",
        status: "OPEN",
        approvalRequired: false,
        failureCount: 2,
        firstFailedAt: "2027-01-02T08:05:00Z",
        lastFailedAt: "2027-01-02T08:55:00Z",
        proposedBy: null,
        proposedAt: null,
        lastReason: null,
      },
    ],
    conversation: [],
    analytics: [],
    file: [],
    reputation: [],
    inspection: [],
  }
}

let store: DeadLetterStore = initialDeadLetters()
const idempotencyCache = new Map<
  string,
  { fingerprint: string; payload: DeadLetter }
>()

export function resetDeadLetterMocks() {
  store = initialDeadLetters()
  idempotencyCache.clear()
}

function envelope(
  status: number,
  code: string,
  message: string,
  path: string
) {
  return {
    timestamp: new Date().toISOString(),
    status,
    error:
      status === 400
        ? "Bad Request"
        : status === 404
          ? "Not Found"
          : status === 409
            ? "Conflict"
            : "Error",
    code,
    message,
    path,
    traceId: "bf04-dlq-trace",
  }
}

function getServiceList(service: string): DeadLetter[] | null {
  if (!(service in store)) return null
  return store[service as DlqService]
}

export const deadLetterHandlers = [
  http.get("*/api/v1/admin/dlq/:service/messages", ({ params, request }) => {
    const service = String(params.service)
    const rows = getServiceList(service)
    const url = new URL(request.url)

    if (!rows) {
      return HttpResponse.json(
        envelope(404, "NOT_FOUND", "Unknown DLQ service", url.pathname),
        { status: 404 }
      )
    }

    const status = url.searchParams.get("status")
    const queue = url.searchParams.get("queue")
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )

    let filtered = [...rows].sort((a, b) =>
      b.lastFailedAt.localeCompare(a.lastFailedAt)
    )
    if (status) {
      filtered = filtered.filter((item) => item.status === status)
    }
    if (queue) {
      filtered = filtered.filter((item) => item.queue === queue)
    }

    const start = page * size
    const content = filtered.slice(start, start + size)
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    })
  }),

  http.post(
    "*/api/v1/admin/dlq/:service/messages/:deadLetterId/replay",
    async ({ params, request }) => {
      const service = String(params.service)
      const deadLetterId = String(params.deadLetterId)
      const url = new URL(request.url)
      const key = request.headers.get("Idempotency-Key")
      if (!key) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Missing Idempotency-Key", url.pathname),
          { status: 400 }
        )
      }

      const body = (await request.json()) as Record<string, unknown>
      const keys = Object.keys(body)
      const reason = typeof body.reason === "string" ? body.reason.trim() : ""
      if (
        keys.length !== 1 ||
        keys[0] !== "reason" ||
        reason.length < 10 ||
        reason.length > 500
      ) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Invalid reason", url.pathname),
          { status: 400 }
        )
      }

      const cacheKey = `replay:${service}:${deadLetterId}:${key}`
      const fingerprint = JSON.stringify({ reason })
      const cached = idempotencyCache.get(cacheKey)
      if (cached) {
        if (cached.fingerprint !== fingerprint) {
          return HttpResponse.json(
            envelope(409, "IDEMPOTENCY_CONFLICT", "Key reused with different payload", url.pathname),
            { status: 409 }
          )
        }
        return HttpResponse.json(cached.payload)
      }

      const rows = getServiceList(service)
      const target = rows?.find((item) => item.deadLetterId === deadLetterId)
      if (!target) {
        return HttpResponse.json(
          envelope(404, "NOT_FOUND", "Dead letter not found", url.pathname),
          { status: 404 }
        )
      }

      if (
        (target.status !== "OPEN" && target.status !== "PARKED") ||
        !target.eventId
      ) {
        return HttpResponse.json(
          envelope(409, "DEAD_LETTER_STATE_CONFLICT", "State conflict", url.pathname),
          { status: 409 }
        )
      }

      const actorId = useAuthStore.getState().userId ?? OPERATOR_ID
      const now = new Date().toISOString()
      if (target.approvalRequired) {
        target.status = "PROPOSED"
        target.proposedBy = actorId
        target.proposedAt = now
      } else {
        target.status = "REPLAYED"
      }
      target.lastReason = reason
      const snapshot = { ...target }
      idempotencyCache.set(cacheKey, { fingerprint, payload: snapshot })
      return HttpResponse.json(snapshot)
    }
  ),

  http.post(
    "*/api/v1/admin/dlq/:service/messages/:deadLetterId/park",
    async ({ params, request }) => {
      const service = String(params.service)
      const deadLetterId = String(params.deadLetterId)
      const url = new URL(request.url)
      const key = request.headers.get("Idempotency-Key")
      if (!key) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Missing Idempotency-Key", url.pathname),
          { status: 400 }
        )
      }

      const body = (await request.json()) as Record<string, unknown>
      const keys = Object.keys(body)
      const reason = typeof body.reason === "string" ? body.reason.trim() : ""
      if (
        keys.length !== 1 ||
        keys[0] !== "reason" ||
        reason.length < 10 ||
        reason.length > 500
      ) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Invalid reason", url.pathname),
          { status: 400 }
        )
      }

      const cacheKey = `park:${service}:${deadLetterId}:${key}`
      const fingerprint = JSON.stringify({ reason })
      const cached = idempotencyCache.get(cacheKey)
      if (cached) {
        if (cached.fingerprint !== fingerprint) {
          return HttpResponse.json(
            envelope(409, "IDEMPOTENCY_CONFLICT", "Key reused with different payload", url.pathname),
            { status: 409 }
          )
        }
        return HttpResponse.json(cached.payload)
      }

      const rows = getServiceList(service)
      const target = rows?.find((item) => item.deadLetterId === deadLetterId)
      if (!target) {
        return HttpResponse.json(
          envelope(404, "NOT_FOUND", "Dead letter not found", url.pathname),
          { status: 404 }
        )
      }

      if (target.status !== "OPEN") {
        return HttpResponse.json(
          envelope(409, "DEAD_LETTER_STATE_CONFLICT", "State conflict", url.pathname),
          { status: 409 }
        )
      }

      target.status = "PARKED"
      target.lastReason = reason
      const snapshot = { ...target }
      idempotencyCache.set(cacheKey, { fingerprint, payload: snapshot })
      return HttpResponse.json(snapshot)
    }
  ),

  http.post(
    "*/api/v1/admin/dlq/:service/messages/:deadLetterId/decision",
    async ({ params, request }) => {
      const service = String(params.service)
      const deadLetterId = String(params.deadLetterId)
      const url = new URL(request.url)
      const key = request.headers.get("Idempotency-Key")
      if (!key) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Missing Idempotency-Key", url.pathname),
          { status: 400 }
        )
      }

      const body = (await request.json()) as Record<string, unknown>
      const keys = Object.keys(body).sort()
      const approve = body.approve
      const reason = typeof body.reason === "string" ? body.reason.trim() : ""
      if (
        keys.length !== 2 ||
        keys[0] !== "approve" ||
        keys[1] !== "reason" ||
        typeof approve !== "boolean" ||
        reason.length < 10 ||
        reason.length > 500
      ) {
        return HttpResponse.json(
          envelope(400, "VALIDATION_FAILED", "Invalid decision payload", url.pathname),
          { status: 400 }
        )
      }

      const cacheKey = `decision:${service}:${deadLetterId}:${key}`
      const fingerprint = JSON.stringify({ approve, reason })
      const cached = idempotencyCache.get(cacheKey)
      if (cached) {
        if (cached.fingerprint !== fingerprint) {
          return HttpResponse.json(
            envelope(409, "IDEMPOTENCY_CONFLICT", "Key reused with different payload", url.pathname),
            { status: 409 }
          )
        }
        return HttpResponse.json(cached.payload)
      }

      const rows = getServiceList(service)
      const target = rows?.find((item) => item.deadLetterId === deadLetterId)
      if (!target) {
        return HttpResponse.json(
          envelope(404, "NOT_FOUND", "Dead letter not found", url.pathname),
          { status: 404 }
        )
      }

      if (target.status !== "PROPOSED") {
        return HttpResponse.json(
          envelope(409, "DEAD_LETTER_STATE_CONFLICT", "State conflict", url.pathname),
          { status: 409 }
        )
      }

      const actorId = useAuthStore.getState().userId ?? ADMIN_SELF_ID
      if (
        target.proposedBy &&
        target.proposedBy.trim().toLowerCase() === actorId.trim().toLowerCase()
      ) {
        return HttpResponse.json(
          envelope(409, "SAME_ACTOR", "Proposer cannot decide", url.pathname),
          { status: 409 }
        )
      }

      target.status = approve ? "REPLAYED" : "OPEN"
      target.lastReason = reason
      if (!approve) {
        target.proposedBy = null
        target.proposedAt = null
      }
      const snapshot = { ...target }
      idempotencyCache.set(cacheKey, { fingerprint, payload: snapshot })
      return HttpResponse.json(snapshot)
    }
  ),
]
