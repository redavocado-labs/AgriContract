import {
  isDeadLetterStatus,
  isDlqService,
  MAX_DEAD_LETTER_QUEUE_LENGTH,
  type DeadLetterRoleMode,
  type DeadLetterStatusFilter,
  type DlqService,
} from "../types/dead-letter"

export const DEAD_LETTER_STATUS_OPTIONS = [
  { key: "OPEN", label: "Đang mở" },
  { key: "PROPOSED", label: "Chờ duyệt" },
  { key: "REPLAYED", label: "Đã gửi lại" },
  { key: "PARKED", label: "Đã cất đi" },
  { key: "ALL", label: "Tất cả" },
]

export function defaultStatusForRole(
  roleMode: DeadLetterRoleMode
): DeadLetterStatusFilter {
  return roleMode === "ADMIN" ? "PROPOSED" : "OPEN"
}

export function parseDeadLetterStatusFilter(
  raw: string | null,
  roleMode: DeadLetterRoleMode
): DeadLetterStatusFilter {
  if (raw === "ALL") return "ALL"
  if (isDeadLetterStatus(raw)) return raw
  return defaultStatusForRole(roleMode)
}

export function parseDeadLetterPageParam(raw: string | null): number {
  const num = Number(raw)
  if (!Number.isInteger(num) || num < 1) return 1
  return num
}

export function parseDeadLetterSearchParams(
  searchParams: URLSearchParams,
  roleMode: DeadLetterRoleMode
): {
  service: DlqService
  statusFilter: DeadLetterStatusFilter
  queueFilter: string
  page: number
} {
  const serviceParam = searchParams.get("service")
  return {
    service: isDlqService(serviceParam) ? serviceParam : "contract",
    statusFilter: parseDeadLetterStatusFilter(
      searchParams.get("status"),
      roleMode
    ),
    queueFilter: (searchParams.get("queue") ?? "")
      .trim()
      .slice(0, MAX_DEAD_LETTER_QUEUE_LENGTH),
    page: parseDeadLetterPageParam(searchParams.get("page")),
  }
}
