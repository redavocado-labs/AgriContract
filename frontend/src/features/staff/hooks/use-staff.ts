import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  createStaffAccount,
  lockStaffAccount,
  searchAccounts,
  setInspectorLicence,
  unlockStaffAccount,
  type CreateStaffAccountRequest,
  type InspectorLicenceRequest,
  type SearchAccountsParams,
  type StaffLockRequest,
} from "../api/staff"

export const staffKeys = {
  all: ["staff"] as const,
  accounts: (params: SearchAccountsParams) =>
    [
      "staff",
      "accounts",
      params.role ?? "ALL",
      params.q?.trim() ?? "",
      params.page ?? 0,
      params.size ?? 20,
    ] as const,
}

export function useStaffAccounts(params: SearchAccountsParams) {
  const trimmed = params.q?.trim() ?? ""
  const canQuery = Boolean(params.role) || trimmed.length >= 2
  const validQuery = trimmed.length === 0 || trimmed.length >= 2

  return useQuery({
    queryKey: staffKeys.accounts(params),
    queryFn: ({ signal }) => searchAccounts(params, signal),
    enabled: canQuery && validQuery,
  })
}

export function useCreateStaffAccount() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: {
      body: CreateStaffAccountRequest
      idempotencyKey: string
    }) => createStaffAccount(input.body, input.idempotencyKey),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: staffKeys.all })
    },
  })
}

export function useLockStaffAccount() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: {
      userId: string
      body: StaffLockRequest
      idempotencyKey: string
    }) => lockStaffAccount(input.userId, input.body, input.idempotencyKey),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: staffKeys.all })
    },
  })
}

export function useUnlockStaffAccount() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: {
      userId: string
      body: StaffLockRequest
      idempotencyKey: string
    }) => unlockStaffAccount(input.userId, input.body, input.idempotencyKey),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: staffKeys.all })
    },
  })
}

export function useSetInspectorLicence() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: {
      userId: string
      body: InspectorLicenceRequest
      idempotencyKey: string
    }) => setInspectorLicence(input.userId, input.body, input.idempotencyKey),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: staffKeys.all })
    },
  })
}
