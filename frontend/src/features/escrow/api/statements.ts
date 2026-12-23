import axios from "axios"
import { apiClient } from "@/shared/api/client"
import { ictDateRangeBounds } from "../lib/presentation"

export type StatementFormat = "pdf" | "csv"

const ACCEPT_BY_FORMAT: Record<StatementFormat, string> = {
  pdf: "application/pdf",
  csv: "text/csv",
}

function decodeArrayBufferError(failure: unknown): unknown {
  if (!axios.isAxiosError(failure) || !failure.response) return failure
  const data: unknown = failure.response.data
  if (data instanceof ArrayBuffer || ArrayBuffer.isView(data)) {
    try {
      const bytes =
        data instanceof ArrayBuffer
          ? new Uint8Array(data)
          : new Uint8Array(data.buffer, data.byteOffset, data.byteLength)
      const text = new TextDecoder("utf-8").decode(bytes)
      failure.response.data = JSON.parse(text) as unknown
    } catch {
      /* Keep raw response when error body is not JSON. */
    }
  }
  return failure
}

/**
 * GET /api/v1/escrows/statements?from=...&to=... (exportEscrowStatement).
 * Chooses PDF or CSV strictly via a single Accept header value.
 */
export async function downloadEscrowStatement(
  fromDate: string,
  toDate: string,
  format: StatementFormat = "pdf"
): Promise<void> {
  const { from, to } = ictDateRangeBounds(fromDate, toDate)
  const accept = ACCEPT_BY_FORMAT[format]

  let responseData: ArrayBuffer
  try {
    const response = await apiClient.get<ArrayBuffer>(
      "/api/v1/escrows/statements",
      {
        params: { from, to },
        headers: { Accept: accept },
        responseType: "arraybuffer",
      }
    )
    responseData = response.data
  } catch (failure) {
    throw decodeArrayBufferError(failure)
  }

  const blob = new Blob([responseData], { type: accept })
  const url = URL.createObjectURL(blob)
  const link = document.createElement("a")
  link.href = url
  link.download = `sao-ke-ky-quy-${fromDate}-${toDate}.${format}`
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}
