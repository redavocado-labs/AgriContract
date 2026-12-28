import { formatDecimalVnd } from "@/shared/lib/decimal-display"

/** A 4-decimal rate as a percent with up to 2 decimals ("6,77%"); null means nothing to divide. */
export function formatRate(rate: number | null): string {
  if (rate === null) return "—"
  const percent = Math.round(rate * 10_000) / 100
  return `${percent.toLocaleString("vi-VN", { maximumFractionDigits: 2 })} %`
}

/** Signed VND amount ("-1.000 ₫" keeps its sign; formatDecimalVnd alone drops it). */
export function formatSignedVnd(value: string): string {
  const negative = value.startsWith("-")
  return `${negative ? "−" : ""}${formatDecimalVnd(value)} ₫`
}

const COMMODITY_LABELS: Record<string, string> = {
  COFFEE: "Cà phê",
  RICE: "Gạo",
  RUBBER: "Cao su",
  CASHEW: "Điều",
}

export function commodityLabel(commodity: string): string {
  return COMMODITY_LABELS[commodity] ?? commodity
}

/** "2026-09" → "09/2026". */
export function monthLabel(month: string): string {
  const [year, m] = month.split("-")
  return `${m}/${year}`
}

/** Year from the input text: 4 digits from 2000 to 2100, otherwise null (the report is not requested). */
export function parseYearInput(text: string): number | null {
  if (!/^\d{4}$/.test(text)) return null
  const year = Number(text)
  return year >= 2000 && year <= 2100 ? year : null
}

/** Month from an <input type="month"> value (YYYY-MM), otherwise null. */
export function parseMonthInput(text: string): string | null {
  const match = /^(\d{4})-(0[1-9]|1[0-2])$/.exec(text)
  if (!match) return null
  const year = Number(match[1])
  return year >= 2000 && year <= 2100 ? text : null
}
