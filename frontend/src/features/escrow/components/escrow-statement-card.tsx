import { useState, type FormEvent } from "react"

import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { downloadEscrowStatement } from "../api/statements"

function formatDateInput(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, "0")
  const d = String(date.getDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

export function EscrowStatementCard() {
  const toast = useToast()
  const today = new Date()
  const monthAgo = new Date(today.getTime() - 30 * 24 * 60 * 60 * 1000)

  const [fromDate, setFromDate] = useState(() => formatDateInput(monthAgo))
  const [toDate, setToDate] = useState(() => formatDateInput(today))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")

  async function handleExport(event: FormEvent) {
    event.preventDefault()
    setError("")
    if (!fromDate || !toDate || fromDate > toDate) {
      setError("Ngày bắt đầu phải nhỏ hơn hoặc bằng ngày kết thúc.")
      return
    }
    const diffDays =
      (new Date(toDate).getTime() - new Date(fromDate).getTime()) /
      (24 * 60 * 60 * 1000)
    if (diffDays > 365) {
      setError("Khoảng thời gian sao kê tối đa là 366 ngày.")
      return
    }

    setBusy(true)
    try {
      await downloadEscrowStatement(fromDate, toDate)
      toast.add({ title: "Đã tải tệp sao kê ký quỹ (CSV).", type: "success" })
    } catch (failure) {
      const parsed = parseApiError(failure)
      setError(parsed.message || "Chưa xuất được sao kê ký quỹ. Thử lại sau.")
    } finally {
      setBusy(false)
    }
  }

  return (
    <section
      id="escrow-statement"
      className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
    >
      <div className="space-y-1">
        <h2 className="text-h3 font-bold text-text-primary">Sao kê ký quỹ</h2>
        <p className="text-caption text-text-secondary">
          Xuất tệp CSV lịch sử khoá tiền, giải ngân và hoàn tiền theo khoảng thời
          gian (tối đa 366 ngày).
        </p>
      </div>

      <form
        className="grid gap-3 sm:grid-cols-2 xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] sm:items-end"
        onSubmit={(e) => void handleExport(e)}
      >
        <TextInput
          id="statement-from"
          label="Từ ngày"
          type="date"
          value={fromDate}
          onChange={(e) => setFromDate(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="statement-to"
          label="Đến ngày"
          type="date"
          value={toDate}
          onChange={(e) => setToDate(e.target.value)}
          required
          disabled={busy}
        />
        <Button
          type="submit"
          variant="outline"
          disabled={busy}
          className="w-full sm:col-span-2 xl:col-span-1 xl:w-auto"
        >
          <span className="ms text-lg" aria-hidden="true">
            download
          </span>
          <span>{busy ? "Đang xuất…" : "Xuất sao kê CSV"}</span>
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
