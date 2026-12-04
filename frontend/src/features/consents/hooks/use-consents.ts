import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { isConsentLedgerEnabled } from "../api/capabilities"
import {
  getConsentStatement,
  listActiveActionConsentStatements,
  listMyConsentHistory,
  listMyConsents,
  setConsent,
  type ConsentChangeRequest,
  type ConsentCode,
} from "../api/consents"

export const consentKeys = {
  all: ["consents"] as const,
  statement: (code: ConsentCode) => ["consents", "statement", code] as const,
  list: (code?: ConsentCode, scopeId?: string) =>
    ["consents", "list", code ?? "ALL", scopeId ?? "ALL"] as const,
  history: (code?: ConsentCode, scopeId?: string) =>
    ["consents", "history", code ?? "ALL", scopeId ?? "ALL"] as const,
  actionStatements: (action?: string) =>
    ["consents", "action-statements", action ?? "ALL"] as const,
}

export function useConsentStatement(code: ConsentCode, enabled = true) {
  return useQuery({
    queryKey: consentKeys.statement(code),
    queryFn: ({ signal }) => getConsentStatement(code, signal),
    enabled: enabled && isConsentLedgerEnabled(),
    staleTime: 5 * 60 * 1000,
  })
}

export function useMyConsents(
  params?: { code?: ConsentCode; scopeId?: string },
  enabled = true
) {
  return useQuery({
    queryKey: consentKeys.list(params?.code, params?.scopeId),
    queryFn: ({ signal }) => listMyConsents(params, signal),
    enabled: enabled && isConsentLedgerEnabled(),
  })
}

export function useSetConsent() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (body: ConsentChangeRequest) => setConsent(body),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: consentKeys.all })
    },
  })
}

export function useMyConsentHistory(
  params?: { code?: ConsentCode; scopeId?: string; page?: number; size?: number },
  enabled = true
) {
  return useQuery({
    queryKey: consentKeys.history(params?.code, params?.scopeId),
    queryFn: ({ signal }) => listMyConsentHistory(params, signal),
    enabled: enabled && isConsentLedgerEnabled(),
  })
}

export function useActionConsentStatements(action?: string, enabled = true) {
  return useQuery({
    queryKey: consentKeys.actionStatements(action),
    queryFn: ({ signal }) => listActiveActionConsentStatements(action, signal),
    enabled: enabled && isConsentLedgerEnabled(),
    staleTime: 5 * 60 * 1000,
  })
}
