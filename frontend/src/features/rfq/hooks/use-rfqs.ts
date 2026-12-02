import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  closeRfq,
  copyRfq,
  createRfq,
  getRfq,
  listMyRfqs,
  listRfqMatches,
  publishRfq,
  updateRfq,
  type RfqInput,
  type RfqStatus,
} from "../api/rfq"

export const rfqKeys = {
  all: ["rfqs"] as const,
  list: (status: RfqStatus | undefined, page: number) =>
    ["rfqs", "list", status ?? "ALL", page] as const,
  detail: (rfqId: string) => ["rfqs", "detail", rfqId] as const,
  matches: (rfqId: string, page: number) =>
    ["rfqs", "matches", rfqId, page] as const,
}

export function useMyRfqs(status?: RfqStatus, page = 0) {
  return useQuery({
    queryKey: rfqKeys.list(status, page),
    queryFn: ({ signal }) => listMyRfqs({ status, page, size: 20 }, signal),
  })
}

export function useRfq(rfqId: string) {
  return useQuery({
    queryKey: rfqKeys.detail(rfqId),
    queryFn: ({ signal }) => getRfq(rfqId, signal),
    enabled: rfqId.length > 0,
  })
}

export function useRfqMatches(rfqId: string, enabled: boolean, page = 0) {
  return useQuery({
    queryKey: rfqKeys.matches(rfqId, page),
    queryFn: ({ signal }) => listRfqMatches(rfqId, { page, size: 20 }, signal),
    enabled: enabled && rfqId.length > 0,
  })
}

export function useCreateRfq() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: RfqInput) => createRfq(input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: rfqKeys.all })
    },
  })
}

export function useUpdateRfq(rfqId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: RfqInput) => updateRfq(rfqId, input),
    onSuccess: (updated) => {
      qc.setQueryData(rfqKeys.detail(rfqId), updated)
      void qc.invalidateQueries({ queryKey: rfqKeys.all })
    },
  })
}

export function usePublishRfq(rfqId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => publishRfq(rfqId),
    onSuccess: (updated) => {
      qc.setQueryData(rfqKeys.detail(rfqId), updated)
      void qc.invalidateQueries({ queryKey: rfqKeys.all })
    },
  })
}

export function useCloseRfq(rfqId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => closeRfq(rfqId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: rfqKeys.all })
    },
  })
}

export function useCopyRfq() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (rfqId: string) => copyRfq(rfqId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: rfqKeys.all })
    },
  })
}
