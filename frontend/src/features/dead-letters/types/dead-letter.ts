export const DLQ_SERVICES = [
  "contract",
  "escrow",
  "bank",
  "audit",
  "user",
  "product",
  "rfq",
  "notification",
  "conversation",
  "analytics",
  "file",
  "reputation",
  "inspection",
] as const

export type DlqService = (typeof DLQ_SERVICES)[number]

export const DLQ_SERVICE_LABELS: Record<DlqService, string> = {
  contract: "Hợp đồng",
  escrow: "Ký quỹ",
  bank: "Ngân hàng",
  audit: "Kiểm toán",
  user: "Tài khoản",
  product: "Nguồn hàng",
  rfq: "Yêu cầu báo giá",
  notification: "Thông báo",
  conversation: "Tin nhắn",
  analytics: "Phân tích",
  file: "Tệp",
  reputation: "Uy tín",
  inspection: "Giám định",
}

export const DLQ_SERVICE_OPTIONS = DLQ_SERVICES.map((value) => ({
  value,
  label: DLQ_SERVICE_LABELS[value],
}))

export function isDlqService(
  value: string | null | undefined
): value is DlqService {
  return Boolean(value && (DLQ_SERVICES as readonly string[]).includes(value))
}

export const DEAD_LETTER_STATUSES = [
  "OPEN",
  "PROPOSED",
  "REPLAYED",
  "PARKED",
] as const

export type DeadLetterStatus = (typeof DEAD_LETTER_STATUSES)[number]

export type DeadLetterStatusFilter = DeadLetterStatus | "ALL"

export function isDeadLetterStatus(
  value: string | null | undefined
): value is DeadLetterStatus {
  return Boolean(
    value && (DEAD_LETTER_STATUSES as readonly string[]).includes(value)
  )
}

export type DeadLetterRoleMode = "OPERATOR" | "ADMIN"

export type DeadLetterActionKind = "replay" | "park" | "approve" | "reject"

export interface DeadLetter {
  deadLetterId: string
  queue: string
  originalRoutingKey: string
  eventId: string | null
  eventType: string | null
  correlationId: string | null
  occurredAt: string | null
  status: DeadLetterStatus
  approvalRequired: boolean
  failureCount: number
  firstFailedAt: string
  lastFailedAt: string
  proposedBy: string | null
  proposedAt: string | null
  lastReason: string | null
}

export interface DeadLetterPage {
  content: DeadLetter[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export const MIN_DEAD_LETTER_REASON_LENGTH = 10
export const MAX_DEAD_LETTER_REASON_LENGTH = 500
export const MAX_DEAD_LETTER_QUEUE_LENGTH = 200
export const DEFAULT_DEAD_LETTER_PAGE_SIZE = 20
