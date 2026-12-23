import { useQuery } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  getContractEscrow,
  getMyEscrowSummary,
  listMyEscrowEntries,
  type ListMyEscrowEntriesParams,
} from "../api/escrow"

export const escrowKeys = {
  all: ["escrow"] as const,
  summary: (userId: string | undefined) => ["escrow", "summary", userId] as const,
  entries: (userId: string | undefined, params: ListMyEscrowEntriesParams) =>
    [
      "escrow",
      "entries",
      userId,
      params.contractId ?? "",
      params.direction ?? "ALL",
      params.from ?? "",
      params.to ?? "",
      params.page ?? 0,
      params.size ?? 20,
    ] as const,
  contract: (contractId: string) => ["escrow", "contract", contractId] as const,
}

export function useMyEscrowSummary() {
  const authenticated = useAuthStore((state) => state.authenticated)
  const userId = useAuthStore((state) => state.userId)
  return useQuery({
    queryKey: escrowKeys.summary(userId),
    queryFn: ({ signal }) => getMyEscrowSummary(signal),
    enabled: authenticated,
  })
}

export function useMyEscrowEntries(
  params: ListMyEscrowEntriesParams,
  enabled = true
) {
  const authenticated = useAuthStore((state) => state.authenticated)
  const userId = useAuthStore((state) => state.userId)
  return useQuery({
    queryKey: escrowKeys.entries(userId, params),
    queryFn: ({ signal }) => listMyEscrowEntries(params, signal),
    enabled: authenticated && enabled,
  })
}

export function useContractEscrow(contractId: string, enabled = true) {
  const authenticated = useAuthStore((state) => state.authenticated)
  return useQuery({
    queryKey: escrowKeys.contract(contractId),
    queryFn: ({ signal }) => getContractEscrow(contractId, signal),
    enabled: authenticated && Boolean(contractId) && enabled,
    retry: (failureCount, error) => {
      const { status } = parseApiError(error)
      if (status === 404 || status === 403 || status === 401) return false
      return failureCount < 1
    },
  })
}
