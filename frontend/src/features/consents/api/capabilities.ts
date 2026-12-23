import { isPlannedMockActive } from "@/shared/api/planned-mock"

/**
 * What the running backend serves today for the consent ledger (issue 851).
 * Flip `ledger.enabled` to `true` when backend ships /api/v1/consents endpoints.
 * The statements of contract actions (issue 849) are served by contract-service and need no flag.
 */
export const consentCapabilities = {
  /** GET/PUT /api/v1/consents, /consents/history, /consents/statements. */
  ledger: {
    enabled: false,
    reason: "Sổ quản lý đồng ý điện tử chưa được máy chủ hỗ trợ.",
  },
} as const

export function isConsentLedgerEnabled(): boolean {
  return consentCapabilities.ledger.enabled || isPlannedMockActive()
}
