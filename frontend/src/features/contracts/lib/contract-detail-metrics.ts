import type { Contract } from "../types/contract"

export interface ContractSummaryMetrics {
  milestoneCount: number
  totalQuantity: number
  totalValue: number
  unitPrice: string | null
}

export function computeContractSummaryMetrics(
  contract: Contract
): ContractSummaryMetrics {
  const schedule = Array.isArray(contract.terms.milestoneSchedule)
    ? contract.terms.milestoneSchedule
    : []
  const milestoneCount = contract.milestones.length || schedule.length

  const totalQuantity =
    contract.milestones.length > 0
      ? contract.milestones.reduce((sum, item) => sum + item.committedQuantity, 0)
      : schedule.length > 0
        ? schedule.reduce((sum, raw) => {
            const qty =
              raw && typeof raw === "object"
                ? Number((raw as Record<string, unknown>).committedQuantity)
                : 0
            return Number.isFinite(qty) ? sum + qty : sum
          }, 0)
        : Number(contract.reservedQuantity ?? 0) || 0

  const rawTotalValue =
    contract.milestones.length > 0
      ? contract.milestones.reduce((sum, item) => {
          const amount = Number(item.batchAmount)
          return Number.isFinite(amount) ? sum + amount : sum
        }, 0)
      : Number(contract.terms.totalContractValue ?? 0)
  const totalValue = Number.isFinite(rawTotalValue) ? rawTotalValue : 0

  const unitPrice =
    contract.milestones[0]?.effectiveUnitPrice ??
    (typeof contract.terms.agreedPrice === "string" ||
    typeof contract.terms.agreedPrice === "number"
      ? String(contract.terms.agreedPrice)
      : typeof contract.terms.unitPrice === "string" ||
          typeof contract.terms.unitPrice === "number"
        ? String(contract.terms.unitPrice)
        : null)

  return { milestoneCount, totalQuantity, totalValue, unitPrice }
}

export function hasLifecycleTabContent(contract: Contract): boolean {
  return (
    contract.status === "ACTIVE" ||
    contract.status === "REPLACEMENT_PENDING" ||
    contract.status === "SUPERSEDE_REFUND_PENDING" ||
    contract.status === "TERMINATED" ||
    contract.status === "SUPERSEDED" ||
    Boolean(contract.mutualTerminationProposal) ||
    Boolean(contract.replacementProposal) ||
    (contract.terminationRights?.length ?? 0) > 0
  )
}
