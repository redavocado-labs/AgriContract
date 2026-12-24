import type { AppRole } from "@/shared/auth/auth-store"
import type { FailedMoneyLeg } from "../api/failed-legs"

export interface FailedMoneyLegActions {
  canRetryDepositLock: boolean
  canRetryRemedyLegs: boolean
  canRetry: boolean
  showAutoRetryNote: boolean
}

export function getFailedMoneyLegActions(
  leg: Pick<FailedMoneyLeg, "kind" | "nextAttemptAt">,
  viewerRoles: readonly AppRole[]
): FailedMoneyLegActions {
  const isOperator = viewerRoles.includes("OPERATOR")
  const canRetryDepositLock = isOperator && leg.kind === "DEPOSIT_LOCK"
  const canRetryRemedyLegs = isOperator && leg.kind === "REMEDY_LEG"
  return {
    canRetryDepositLock,
    canRetryRemedyLegs,
    canRetry: canRetryDepositLock || canRetryRemedyLegs,
    showAutoRetryNote:
      leg.kind === "SETTLEMENT_LEG" && leg.nextAttemptAt !== null,
  }
}
