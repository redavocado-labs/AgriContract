import { apiClient } from "@/shared/api/client"

export interface RecordManualPriceInput {
  commodity: "COFFEE"
  itemName: string
  province: string
  /** Canonical VND/kg string with 2 decimals, e.g. "120500.00". */
  price: string
  /** Business date YYYY-MM-DD (not in the future). */
  capturedAt: string
  referenceSource: string
  reason: string
}

/**
 * POST /api/v1/prices/manual (pricing-service, OPERATOR only).
 * Records one manual reference price row with Idempotency-Key.
 */
export async function recordManualPrice(
  input: RecordManualPriceInput,
  idempotencyKey: string
): Promise<unknown> {
  const { data } = await apiClient.post<unknown>("/api/v1/prices/manual", input, {
    headers: { "Idempotency-Key": idempotencyKey },
  })
  return data
}
