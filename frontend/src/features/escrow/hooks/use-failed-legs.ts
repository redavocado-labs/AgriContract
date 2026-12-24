import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { retryDepositLock } from "@/features/contracts"
import { retryRemedyLegs } from "@/features/milestones"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  listFailedMoneyLegs,
  type FailedMoneyLegKind,
  type ListFailedMoneyLegsParams,
} from "../api/failed-legs"

export const failedLegKeys = {
  all: ["escrow", "failed-legs"] as const,
  list: (params: ListFailedMoneyLegsParams) =>
    [
      "escrow",
      "failed-legs",
      params.kind ?? "ALL",
      params.page ?? 0,
      params.size ?? 20,
    ] as const,
}

export function useFailedMoneyLegs(params: ListFailedMoneyLegsParams = {}) {
  const authenticated = useAuthStore((state) => state.authenticated)
  return useQuery({
    queryKey: failedLegKeys.list(params),
    queryFn: ({ signal }) => listFailedMoneyLegs(params, signal),
    enabled: authenticated,
  })
}

export function useRetryFailedMoneyLeg() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (input: {
      kind: Extract<FailedMoneyLegKind, "DEPOSIT_LOCK" | "REMEDY_LEG">
      contractId: string
      idempotencyKey: string
    }) => {
      if (input.kind === "DEPOSIT_LOCK") {
        await retryDepositLock(input.contractId, input.idempotencyKey)
      } else {
        await retryRemedyLegs(input.contractId, input.idempotencyKey)
      }
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: failedLegKeys.all })
    },
  })
}
