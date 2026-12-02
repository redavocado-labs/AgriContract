import type { RfqResponse } from "../api/rfq"

export interface RfqAvailableActions {
  canEdit: boolean
  canChangeCoffeeType: boolean
  canPublish: boolean
  canClose: boolean
  canCopy: boolean
  canViewMatches: boolean
}

/**
 * Rule R-07: single source of truth for what the buyer can do on an RFQ.
 * Per D130:
 * - DRAFT: edit all fields (including coffeeType), publish, close, copy.
 * - OPEN: edit all fields EXCEPT coffeeType (each edit bumps version), close, copy, view matches.
 * - CLOSED: read-only, cannot reopen; buyer can copy to create a new DRAFT RFQ.
 */
export function getRfqAvailableActions(rfq: RfqResponse): RfqAvailableActions {
  const isDraft = rfq.status === "DRAFT"
  const isOpen = rfq.status === "OPEN"

  return {
    canEdit: isDraft || isOpen,
    canChangeCoffeeType: isDraft,
    canPublish: isDraft,
    canClose: isDraft || isOpen,
    canCopy: true,
    canViewMatches: isOpen || rfq.status === "CLOSED",
  }
}
