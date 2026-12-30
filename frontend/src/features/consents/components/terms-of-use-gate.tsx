import { useState, type ReactNode } from "react"
import { useQueryClient } from "@tanstack/react-query"

import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { SkeletonText } from "@/shared/ui/skeleton"
import {
  consentKeys,
  useConsentStatement,
  useMyConsents,
  useSetConsent,
} from "../hooks/use-consents"
import { consentErrorMessage } from "../lib/presentation"
import { TermsOfUseField } from "./terms-of-use-field"

/**
 * Holds back the application until this account has accepted the terms of use version in force (D136): after a
 * registration whose consent call failed, for accounts older than the ledger, and when a new version starts.
 */
export function TermsOfUseGate({
  children,
  renderBlocked,
}: {
  children: ReactNode
  /** Wraps the prompt in the page shell, so that signing out stays possible. */
  renderBlocked: (prompt: ReactNode) => ReactNode
}) {
  const statement = useConsentStatement("TERMS_OF_USE")
  const mine = useMyConsents({ code: "TERMS_OF_USE" })
  const terms = statement.data
  const consents = mine.data

  if (terms && consents) {
    const accepted = consents.some(
      (item) =>
        item.code === "TERMS_OF_USE" &&
        item.granted &&
        item.statementVersion === terms.statementVersion
    )
    return accepted ? children : renderBlocked(<AcceptTerms />)
  }
  const failed = [statement, mine].filter((query) => query.isError)
  if (failed.length > 0)
    return renderBlocked(
      <ErrorState
        error={failed[0]!.error}
        title="Không kiểm tra được trạng thái chấp thuận Điều khoản sử dụng"
        description="Vui lòng thử tải lại sau ít phút."
        onRetry={() => failed.forEach((query) => void query.refetch())}
      />
    )
  return renderBlocked(<SkeletonText className="h-24" />)
}

function AcceptTerms() {
  const client = useQueryClient()
  const { data: terms } = useConsentStatement("TERMS_OF_USE")
  const accept = useSetConsent()
  const [checkedVersion, setCheckedVersion] = useState<string | null>(null)
  // A tick belongs to the wording it was given for: a new version starts unticked.
  const checked = Boolean(terms) && checkedVersion === terms?.statementVersion

  return (
    <form
      noValidate
      className="mx-auto w-full max-w-(--container-form) space-y-5"
      onSubmit={(event) => {
        event.preventDefault()
        if (!terms || !checked || accept.isPending) return
        accept.mutate(
          {
            code: "TERMS_OF_USE",
            scopeType: "PLATFORM",
            scopeId: "platform",
            granted: true,
            statementVersion: terms.statementVersion,
            presentedStatementHash: terms.statementHash,
          },
          {
            onError: () =>
              void client.invalidateQueries({ queryKey: consentKeys.all }),
          }
        )
      }}
    >
      <Banner variant="info">
        Bạn cần chấp thuận Điều khoản sử dụng đang có hiệu lực để tiếp tục dùng
        nền tảng.
      </Banner>
      <TermsOfUseField
        checked={checked}
        disabled={accept.isPending}
        onCheckedChange={(next) =>
          setCheckedVersion(next && terms ? terms.statementVersion : null)
        }
      />
      {accept.isError ? (
        <Banner role="alert" variant="danger">
          {consentErrorMessage(accept.error)}
        </Banner>
      ) : null}
      <Button type="submit" size="lg" disabled={!checked || accept.isPending}>
        {accept.isPending ? "Đang lưu…" : "Đồng ý và tiếp tục"}
      </Button>
    </form>
  )
}
