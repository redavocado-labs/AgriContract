import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import {
  DEAD_LETTER_STATUSES,
  DEFAULT_DEAD_LETTER_PAGE_SIZE,
  MAX_DEAD_LETTER_QUEUE_LENGTH,
  type DeadLetter,
  type DeadLetterPage,
  type DeadLetterStatus,
  type DlqService,
} from "../types/dead-letter"

export const deadLetterStatusSchema = z.enum(DEAD_LETTER_STATUSES)

export const deadLetterWireSchema = z.object({
  deadLetterId: z.string(),
  queue: z.string(),
  originalRoutingKey: z.string(),
  eventId: z.string().nullish(),
  eventType: z.string().nullish(),
  correlationId: z.string().nullish(),
  occurredAt: z.string().nullish(),
  status: deadLetterStatusSchema,
  approvalRequired: z.boolean(),
  failureCount: z.number().int().min(1),
  firstFailedAt: z.string(),
  lastFailedAt: z.string(),
  proposedBy: z.string().nullish(),
  proposedAt: z.string().nullish(),
  lastReason: z.string().nullish(),
})

export const deadLetterPageWireSchema = z.object({
  content: z.array(deadLetterWireSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})

type DeadLetterWire = z.infer<typeof deadLetterWireSchema>

function mapDeadLetter(wire: DeadLetterWire): DeadLetter {
  return {
    deadLetterId: wire.deadLetterId,
    queue: wire.queue,
    originalRoutingKey: wire.originalRoutingKey,
    eventId: wire.eventId ?? null,
    eventType: wire.eventType ?? null,
    correlationId: wire.correlationId ?? null,
    occurredAt: wire.occurredAt ?? null,
    status: wire.status,
    approvalRequired: wire.approvalRequired,
    failureCount: wire.failureCount,
    firstFailedAt: wire.firstFailedAt,
    lastFailedAt: wire.lastFailedAt,
    proposedBy: wire.proposedBy ?? null,
    proposedAt: wire.proposedAt ?? null,
    lastReason: wire.lastReason ?? null,
  }
}

export interface ListDeadLettersParams {
  service: DlqService
  status?: DeadLetterStatus
  queue?: string
  page?: number
  size?: number
}

export async function listDeadLetters(
  params: ListDeadLettersParams,
  signal?: AbortSignal
): Promise<DeadLetterPage> {
  const query: Record<string, string | number> = {
    page: Math.max(0, params.page ?? 0),
    size: Math.min(
      100,
      Math.max(1, params.size ?? DEFAULT_DEAD_LETTER_PAGE_SIZE)
    ),
  }
  if (params.status) {
    query.status = params.status
  }
  const trimmedQueue = params.queue?.trim()
  if (trimmedQueue) {
    query.queue = trimmedQueue.slice(0, MAX_DEAD_LETTER_QUEUE_LENGTH)
  }

  const { data } = await apiClient.get(
    `/api/v1/admin/dlq/${params.service}/messages`,
    { params: query, signal }
  )
  const parsed = deadLetterPageWireSchema.parse(data)
  return {
    content: parsed.content.map(mapDeadLetter),
    page: parsed.page,
    size: parsed.size,
    totalElements: parsed.totalElements,
    totalPages: parsed.totalPages,
  }
}

export interface ReplayDeadLetterInput {
  service: DlqService
  deadLetterId: string
  reason: string
  idempotencyKey: string
}

export async function replayDeadLetter(
  input: ReplayDeadLetterInput
): Promise<DeadLetter> {
  const { data } = await apiClient.post(
    `/api/v1/admin/dlq/${input.service}/messages/${input.deadLetterId}/replay`,
    { reason: input.reason.trim() },
    { headers: { "Idempotency-Key": input.idempotencyKey } }
  )
  return mapDeadLetter(deadLetterWireSchema.parse(data))
}

export interface ParkDeadLetterInput {
  service: DlqService
  deadLetterId: string
  reason: string
  idempotencyKey: string
}

export async function parkDeadLetter(
  input: ParkDeadLetterInput
): Promise<DeadLetter> {
  const { data } = await apiClient.post(
    `/api/v1/admin/dlq/${input.service}/messages/${input.deadLetterId}/park`,
    { reason: input.reason.trim() },
    { headers: { "Idempotency-Key": input.idempotencyKey } }
  )
  return mapDeadLetter(deadLetterWireSchema.parse(data))
}

export interface DecideDeadLetterInput {
  service: DlqService
  deadLetterId: string
  approve: boolean
  reason: string
  idempotencyKey: string
}

export async function decideDeadLetterReplay(
  input: DecideDeadLetterInput
): Promise<DeadLetter> {
  const { data } = await apiClient.post(
    `/api/v1/admin/dlq/${input.service}/messages/${input.deadLetterId}/decision`,
    { approve: input.approve, reason: input.reason.trim() },
    { headers: { "Idempotency-Key": input.idempotencyKey } }
  )
  return mapDeadLetter(deadLetterWireSchema.parse(data))
}
