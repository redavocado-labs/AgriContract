const DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/
export const MAX_AUDIT_EXPORT_DAYS = 31

export function ictTodayDateString(now = new Date()): string {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Ho_Chi_Minh",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(now)
  const y = parts.find((p) => p.type === "year")?.value ?? "2026"
  const m = parts.find((p) => p.type === "month")?.value ?? "01"
  const d = parts.find((p) => p.type === "day")?.value ?? "01"
  return `${y}-${m}-${d}`
}

export function addDaysToCalendarDate(
  dateString: string,
  deltaDays: number
): string {
  const match = DATE_PATTERN.exec(dateString.trim())
  if (!match) return dateString
  const next = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + deltaDays)
  )
  const y = next.getUTCFullYear()
  const m = String(next.getUTCMonth() + 1).padStart(2, "0")
  const d = String(next.getUTCDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

export function auditExportIctRange(
  fromDate: string,
  toDate: string
): { from: string; to: string; days: number } | { error: string } {
  if (!DATE_PATTERN.test(fromDate) || !DATE_PATTERN.test(toDate)) {
    return { error: "Vui lòng chọn đầy đủ ngày bắt đầu và ngày kết thúc." }
  }
  const from = `${fromDate}T00:00:00+07:00`
  const to = `${addDaysToCalendarDate(toDate, 1)}T00:00:00+07:00`
  const fromMs = Date.parse(from)
  const toMs = Date.parse(to)
  if (!Number.isFinite(fromMs) || !Number.isFinite(toMs) || fromMs >= toMs) {
    return { error: "Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu." }
  }
  const days = Math.round((toMs - fromMs) / 86_400_000)
  if (days > MAX_AUDIT_EXPORT_DAYS) {
    return { error: "Mỗi lần xuất tối đa 31 ngày." }
  }
  return { from, to, days }
}
