import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { isConsentLedgerEnabled } from "../api/capabilities"
import { fillStatement } from "../lib/fill-statement"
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
    enabled,
    staleTime: 5 * 60 * 1000,
  })
}

/** The sentence to show for one action, ready to tick once `text` is set. */
export interface ActionStatement {
  text: string | null
  version: string | null
  failed: boolean
  retry: () => void
}

/**
 * The statement in force for a code such as CONFIRM_CLEAN_RECEIPT_AS_BUYER, word for word from the server with the
 * placeholders filled (consent audit §2). `code` null while the action is not chosen yet.
 */
export function useActionStatement(
  code: string | null,
  values?: Record<string, string>
): ActionStatement {
  const query = useActionConsentStatements(undefined, code !== null)
  const statement = query.data?.find((item) => item.code === code)
  const text = statement ? fillStatement(statement.text, values) : null
  return {
    text,
    version: text === null ? null : statement!.statementVersion,
    failed: code !== null && !query.isFetching && text === null,
    retry: () => void query.refetch(),
  }
}
