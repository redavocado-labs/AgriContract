import { apiClient } from "@/shared/api/client"
import type { ParticipantRole } from "../types/contract"

export type PurchaseListingFormat = "PDF" | "XLSX"

const DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/

export function nextCalendarDate(dateString: string): string {
  const match = DATE_PATTERN.exec(dateString.trim())
  if (!match) return dateString
  const next = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + 1)
  )
  const y = next.getUTCFullYear()
  const m = String(next.getUTCMonth() + 1).padStart(2, "0")
  const d = String(next.getUTCDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

/**
 * listContracts accepts inclusive YYYY-MM-DD dates; exportMyContracts expects
 * ICT instants with `to` exclusive (next day 00:00:00+07:00).
 */
export function contractListDatesToExportInstants(params: {
  from?: string
  to?: string
}): { from?: string; to?: string } {
  const from =
    params.from && DATE_PATTERN.test(params.from.trim())
      ? `${params.from.trim()}T00:00:00+07:00`
      : undefined
  const to =
    params.to && DATE_PATTERN.test(params.to.trim())
      ? `${nextCalendarDate(params.to.trim())}T00:00:00+07:00`
      : undefined
  return { from, to }
}

export function validatePurchaseListingRange(
  from: string,
  to: string
): string | null {
  if (!DATE_PATTERN.test(from) || !DATE_PATTERN.test(to)) {
    return "Vui lòng chọn đầy đủ ngày bắt đầu và ngày kết thúc."
  }
  const start = Date.parse(`${from}T00:00:00Z`)
  const end = Date.parse(`${to}T00:00:00Z`)
  if (!Number.isFinite(start) || !Number.isFinite(end) || end < start) {
    return "Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu."
  }
  const days = Math.round((end - start) / (24 * 60 * 60 * 1000))
  if (days > 366) {
    return "Khoảng thời gian bảng kê tối đa 366 ngày."
  }
  return null
}

function triggerDownload(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement("a")
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

function parseFilename(
  header: string | undefined,
  fallback: string
): string {
  if (!header) return fallback
  const match = /filename\*?=(?:UTF-8'')?"?([^";\n]+)"?/i.exec(header)
  if (!match?.[1]) return fallback
  try {
    return decodeURIComponent(match[1])
  } catch {
    return match[1]
  }
}

export interface ExportMyContractsParams {
  role?: ParticipantRole
  status?: string
  q?: string
  needsMySignature?: boolean
  from?: string
  to?: string
}

export async function exportMyContractsCsv(
  params: ExportMyContractsParams
): Promise<void> {
  const trimmedQ = params.q?.trim()
  const { from, to } = contractListDatesToExportInstants({
    from: params.from,
    to: params.to,
  })
  const response = await apiClient.get("/api/v1/contracts/export", {
    params: {
      ...(params.role ? { role: params.role } : {}),
      ...(params.status ? { status: params.status } : {}),
      ...(trimmedQ ? { q: trimmedQ.slice(0, 100) } : {}),
      ...(params.needsMySignature ? { needsMySignature: true } : {}),
      ...(from ? { from } : {}),
      ...(to ? { to } : {}),
    },
    responseType: "arraybuffer",
  })
  const blob =
    response.data instanceof Blob
      ? response.data
      : new Blob([response.data], { type: "text/csv;charset=utf-8" })
  const filename = parseFilename(
    response.headers?.["content-disposition"],
    "hop-dong-agricontract.csv"
  )
  triggerDownload(blob, filename)
}

export async function exportPurchaseListing(params: {
  from: string
  to: string
  format: PurchaseListingFormat
}): Promise<void> {
  const rangeError = validatePurchaseListingRange(params.from, params.to)
  if (rangeError) throw new Error(rangeError)
  const response = await apiClient.get("/api/v1/contracts/purchase-listings", {
    params,
    responseType: "arraybuffer",
  })
  const mime =
    params.format === "PDF"
      ? "application/pdf"
      : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
  const ext = params.format === "PDF" ? "pdf" : "xlsx"
  const blob =
    response.data instanceof Blob
      ? response.data
      : new Blob([response.data], { type: mime })
  const filename = parseFilename(
    response.headers?.["content-disposition"],
    `bang-ke-02-tndn-${params.from}_${params.to}.${ext}`
  )
  triggerDownload(blob, filename)
}
