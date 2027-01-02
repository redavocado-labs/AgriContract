import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  decideDeadLetterReplay,
  listDeadLetters,
  parkDeadLetter,
  replayDeadLetter,
  type DecideDeadLetterInput,
  type ListDeadLettersParams,
  type ParkDeadLetterInput,
  type ReplayDeadLetterInput,
} from "../api/dead-letters"

export const deadLetterKeys = {
  all: ["dead-letters"] as const,
  list: (params: ListDeadLettersParams) =>
    [
      "dead-letters",
      "list",
      params.service,
      params.status ?? "ALL",
      params.queue?.trim() ?? "",
      params.page ?? 0,
      params.size ?? 20,
    ] as const,
}

export function useDeadLetters(params: ListDeadLettersParams) {
  const authenticated = useAuthStore((state) => state.authenticated)
  return useQuery({
    queryKey: deadLetterKeys.list(params),
    queryFn: ({ signal }) => listDeadLetters(params, signal),
    enabled: authenticated,
    retry: false,
  })
}

export function useReplayDeadLetter() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: ReplayDeadLetterInput) => replayDeadLetter(input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: deadLetterKeys.all })
    },
  })
}

export function useParkDeadLetter() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: ParkDeadLetterInput) => parkDeadLetter(input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: deadLetterKeys.all })
    },
  })
}

export function useDecideDeadLetterReplay() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: DecideDeadLetterInput) => decideDeadLetterReplay(input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: deadLetterKeys.all })
    },
  })
}
