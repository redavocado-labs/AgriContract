import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  approveReputationAction,
  listActiveReputationLocks,
  listElevatedRiskPairs,
  listReputationActions,
  proposeReputationAction,
  rejectReputationAction,
  type ProposeReputationActionInput,
  type ReputationActionStatus,
} from "../api/governance"

export function useActiveReputationLocks(
  userId: string,
  page: number,
  enabled = true
) {
  return useQuery({
    queryKey: ["reputation-locks", userId.trim(), page],
    queryFn: ({ signal }) =>
      listActiveReputationLocks({ userId, page, size: 20 }, signal),
    enabled,
    retry: false,
  })
}

export function useElevatedRiskPairs(page: number, enabled = true) {
  return useQuery({
    queryKey: ["reputation-aml-pairs", page],
    queryFn: ({ signal }) => listElevatedRiskPairs({ page, size: 20 }, signal),
    enabled,
    retry: false,
  })
}

export function useReputationActions(
  params: { status?: ReputationActionStatus; mine?: boolean; page: number },
  enabled = true
) {
  return useQuery({
    queryKey: [
      "reputation-actions",
      params.status ?? "ALL",
      Boolean(params.mine),
      params.page,
    ],
    queryFn: ({ signal }) =>
      listReputationActions(
        {
          status: params.status,
          mine: params.mine,
          page: params.page,
          size: 20,
        },
        signal
      ),
    enabled,
    retry: false,
  })
}

function invalidateGovernanceQueries(cache: ReturnType<typeof useQueryClient>) {
  void cache.invalidateQueries({ queryKey: ["reputation-locks"] })
  void cache.invalidateQueries({ queryKey: ["reputation-aml-pairs"] })
  void cache.invalidateQueries({ queryKey: ["reputation-actions"] })
}

export function useProposeReputationAction() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      input,
      idempotencyKey,
    }: {
      input: ProposeReputationActionInput
      idempotencyKey: string
    }) => proposeReputationAction(input, idempotencyKey),
    onSuccess: () => invalidateGovernanceQueries(cache),
  })
}

export function useDecideReputationAction() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      actionId,
      decision,
      note,
      idempotencyKey,
    }: {
      actionId: string
      decision: "approve" | "reject"
      note: string
      idempotencyKey: string
    }) =>
      decision === "approve"
        ? approveReputationAction(actionId, note, idempotencyKey)
        : rejectReputationAction(actionId, note, idempotencyKey),
    onSuccess: () => invalidateGovernanceQueries(cache),
  })
}
