import { Link } from "react-router-dom"

import { Checkbox } from "@/shared/ui/checkbox"
import { useConsentStatement } from "../hooks/use-consents"
import { StatementUnavailable } from "./statement-unavailable"

interface TermsOfUseFieldProps {
  checked: boolean
  onCheckedChange: (checked: boolean) => void
  disabled?: boolean
  error?: string | null
}

/** The terms of use in force, word for word from the server. No checkbox until the sentence is on screen. */
export function TermsOfUseField({
  checked,
  onCheckedChange,
  disabled,
  error,
}: TermsOfUseFieldProps) {
  const query = useConsentStatement("TERMS_OF_USE")
  const terms = query.data

  return (
    <section className="space-y-3 rounded-md border border-border bg-surface p-5 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-h3 font-bold text-text-primary">
          Chấp thuận Điều khoản sử dụng
          {terms ? ` (Phiên bản ${terms.statementVersion})` : ""}
        </h2>
        <Link
          to="/terms"
          target="_blank"
          rel="noopener noreferrer"
          className="text-meta font-semibold text-primary underline underline-offset-4 hover:text-primary-hover"
        >
          Đọc toàn văn điều khoản
        </Link>
      </div>
      {terms ? (
        <Checkbox
          checked={checked}
          disabled={disabled}
          onCheckedChange={(next) => onCheckedChange(Boolean(next))}
          label={terms.text}
        />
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
      {error ? (
        <p role="alert" className="text-meta text-danger">
          {error}
        </p>
      ) : null}
    </section>
  )
}
