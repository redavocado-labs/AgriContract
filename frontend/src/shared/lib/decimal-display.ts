/** Format decimal text without converting financial values to floating point. */
export function formatDecimalVnd(value: string) {
  if (!/^-?\d+(\.\d+)?$/.test(value)) return "Chưa xác định"
  const [whole = "", fraction] = value.replace(/^-/, "").split(".")
  const grouped = whole
    .replace(/^0+(?=\d)/, "")
    .replace(/\B(?=(\d{3})+(?!\d))/g, ".")
  return grouped + (fraction && /[1-9]/.test(fraction) ? `,${fraction}` : "")
}

/** Format quantity in kilograms with Vietnamese thousand separators (C-03). */
export function formatQuantityKg(value: number | string | null | undefined) {
  const numeric = typeof value === "string" ? Number(value) : value
  if (numeric === null || numeric === undefined || !Number.isFinite(numeric)) {
    return "0 kg"
  }
  return `${new Intl.NumberFormat("vi-VN").format(numeric)} kg`
}
