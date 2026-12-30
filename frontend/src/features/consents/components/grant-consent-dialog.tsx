import { useState } from "react"
import { useQueryClient } from "@tanstack/react-query"

import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { Modal } from "@/shared/ui/modal"
import type { ConsentState } from "../api/consents"
import {
  consentKeys,
  useConsentStatement,
  useSetConsent,
} from "../hooks/use-consents"
import { CONSENT_CODE_META, consentErrorMessage } from "../lib/presentation"
import { StatementUnavailable } from "./statement-unavailable"

/**
 * Turns one consent on. The ledger keeps the wording the person saw (design §12), so the server's sentence is on
 * screen before the grant, and the version and hash sent are those of that sentence.
 */
export function GrantConsentDialog({
  item,
  onClose,
  onGranted,
}: {
  item: ConsentState
  onClose: () => void
  onGranted: () => void
}) {
  const client = useQueryClient()
  const query = useConsentStatement(item.code)
  const grant = useSetConsent()
  const [checkedHash, setCheckedHash] = useState<string | null>(null)
  const statement = query.data
  // A tick belongs to the wording it was given for: a new wording starts unticked.
  const checked = Boolean(statement) && checkedHash === statement?.statementHash

  function handleGrant() {
    if (!statement || !checked || grant.isPending) return
    grant.mutate(
      {
        code: item.code,
        scopeType: item.scopeType,
        scopeId: item.scopeId,
        granted: true,
        statementVersion: statement.statementVersion,
        presentedStatementHash: statement.statementHash,
      },
      {
        onSuccess: onGranted,
        onError: () =>
          void client.invalidateQueries({
            queryKey: consentKeys.statement(item.code),
          }),
      }
    )
  }

  return (
    <Modal
      open
      onOpenChange={(open) => {
        if (!open && !grant.isPending) onClose()
      }}
      title={CONSENT_CODE_META[item.code].title}
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={grant.isPending}
            onClick={onClose}
          >
            Huỷ
          </Button>
          <Button
            type="button"
            disabled={!checked || grant.isPending}
            onClick={handleGrant}
          >
            {grant.isPending ? "Đang lưu…" : "Xác nhận đồng ý"}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        {statement ? (
          <>
            <Checkbox
              checked={checked}
              disabled={grant.isPending}
              onCheckedChange={(next) =>
                setCheckedHash(next ? statement.statementHash : null)
              }
              label={statement.text}
            />
            <p className="text-caption text-text-muted">
              {`Phiên bản ${statement.statementVersion}`}
            </p>
          </>
        ) : (
          <StatementUnavailable
            statement={{
              text: null,
              version: null,
              failed: query.isError && !query.isFetching,
              retry: () => void query.refetch(),
            }}
          />
        )}
        {grant.isError ? (
          <Banner role="alert" variant="danger">
            {consentErrorMessage(grant.error)}
          </Banner>
        ) : null}
      </div>
    </Modal>
  )
}
