import { useState, type FormEvent } from "react"

import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  downloadEscrowStatement,
  type StatementFormat,
} from "../api/statements"
import {
  MAX_STATEMENT_RANGE_DAYS,
  escrowErrorMessage,
  validateIctDateRange,
} from "../lib/presentation"

function formatDateInput(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, "0")
  const d = String(date.getDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

const FORMAT_OPTIONS = [
  { key: "pdf", label: "PDF" },
  { key: "csv", label: "CSV" },
]

export function EscrowStatementCard() {
  const toast = useToast()
  const today = new Date()
  const monthAgo = new Date(today.getTime() - 30 * 24 * 60 * 60 * 1000)

  const [format, setFormat] = useState<StatementFormat>("pdf")
  const [fromDate, setFromDate] = useState(() => formatDateInput(monthAgo))
  const [toDate, setToDate] = useState(() => formatDateInput(today))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")

  async function handleExport(event: FormEvent) {
    event.preventDefault()
    setError("")
    const rangeError = validateIctDateRange(
      fromDate,
      toDate,
      MAX_STATEMENT_RANGE_DAYS
    )
    if (rangeError) {
      setError(rangeError)
      return
    }

    setBusy(true)
    try {
      await downloadEscrowStatement(fromDate, toDate, format)
      toast.add({
        title:
          format === "pdf"
            ? "Đã tải tệp sao kê ký quỹ (PDF)."
            : "Đã tải tệp sao kê ký quỹ (CSV).",
        type: "success",
      })
    } catch (failure) {
      setError(escrowErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  const submitLabel = busy
    ? "Đang xuất…"
    : format === "pdf"
      ? "Xuất sao kê PDF"
      : "Xuất sao kê CSV"

  return (
    <section
      id="escrow-statement"
      aria-labelledby="escrow-statement-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="space-y-1">
        <h2
          id="escrow-statement-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Sao kê ký quỹ
        </h2>
        <p className="text-caption text-text-secondary">
          Xuất sao kê lịch sử khoá tiền, giải ngân và hoàn tiền theo khoảng ngày
          (tối đa 366 ngày).
        </p>
      </div>

      <form
        className="space-y-4"
        onSubmit={(event) => void handleExport(event)}
        noValidate
      >
        <div className="space-y-1.5">
          <p className="text-caption text-text-primary">Định dạng tệp</p>
          <SegmentedControl
            options={FORMAT_OPTIONS}
            value={format}
            onChange={(value) => setFormat(value as StatementFormat)}
            aria-label="Chọn định dạng sao kê"
          />
        </div>

        <div className="grid gap-3">
          <TextInput
            id="statement-from"
            label="Từ ngày"
            type="date"
            value={fromDate}
            onChange={(event) => setFromDate(event.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="statement-to"
            label="Đến ngày"
            type="date"
            value={toDate}
            onChange={(event) => setToDate(event.target.value)}
            required
            disabled={busy}
          />
        </div>

        <Button
          type="submit"
          variant="outline"
          disabled={busy}
          className="w-full"
        >
          <span className="ms text-lg" aria-hidden="true">
            download
          </span>
          <span>{submitLabel}</span>
        </Button>
      </form>

      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}
    </section>
  )
}
