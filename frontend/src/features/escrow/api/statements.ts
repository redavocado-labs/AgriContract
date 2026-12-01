import { apiClient } from "@/shared/api/client"

/**
 * GET /api/v1/escrows/statements?from=...&to=... (EscrowStatementController).
 * Returns a UTF-8 CSV blob of ledger entries for the authenticated participant.
 */
export async function downloadEscrowStatement(
  fromDate: string,
  toDate: string
): Promise<void> {
  const from = `${fromDate}T00:00:00+07:00`
  const to = `${toDate}T23:59:59+07:00`
  const response = await apiClient.get<Blob>("/api/v1/escrows/statements", {
    params: { from, to },
    responseType: "blob",
  })
  const url = URL.createObjectURL(response.data)
  const link = document.createElement("a")
  link.href = url
  link.download = `sao-ke-ky-quy-${fromDate}-${toDate}.csv`
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}
