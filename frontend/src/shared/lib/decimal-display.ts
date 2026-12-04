/**
 * Format decimal text without converting financial values to floating point. SRS IV.2.1: money always shows two
 * decimals ("96.000,00"); a longer fraction is kept as sent, never rounded.
 */
export function formatDecimalVnd(value: string) {
  if (!/^-?\d+(\.\d+)?$/.test(value)) return "Chưa xác định"
  const [whole = "", fraction = ""] = value.replace(/^-/, "").split(".")
  const grouped = whole
    .replace(/^0+(?=\d)/, "")
    .replace(/\B(?=(\d{3})+(?!\d))/g, ".")
  return `${grouped},${fraction.padEnd(2, "0")}`
}

/** Format quantity in kilograms with Vietnamese thousand separators (C-03). */
export function formatQuantityKg(value: number | string | null | undefined) {
  const numeric = typeof value === "string" ? Number(value) : value
  if (numeric === null || numeric === undefined || !Number.isFinite(numeric)) {
    return "0 kg"
  }
  return `${new Intl.NumberFormat("vi-VN").format(numeric)} kg`
}
