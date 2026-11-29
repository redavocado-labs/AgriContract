import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"

export function ProposeActionDialog({
  open,
  onOpenChange,
  title,
  targetSummary,
  confirmLabel,
  busy,
  error,
  onSubmit,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: string
  targetSummary: string
  confirmLabel: string
  busy: boolean
  error: string
  onSubmit: (reason: string) => void
}) {
  const [reason, setReason] = useState("")

  return (
    <Modal
      open={open}
      onOpenChange={(next) => {
        if (!busy) {
          if (!next) setReason("")
          onOpenChange(next)
        }
      }}
      title={title}
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={busy}
            onClick={() => onOpenChange(false)}
          >
            Huỷ
          </Button>
          <Button
            type="submit"
            form="reputation-propose-form"
            disabled={busy || !reason.trim()}
          >
            {busy ? "Đang gửi đề xuất…" : confirmLabel}
          </Button>
        </>
      }
    >
      <form
        id="reputation-propose-form"
        className="space-y-3"
        onSubmit={(event) => {
          event.preventDefault()
          if (reason.trim()) onSubmit(reason.trim())
        }}
      >
        <p className="text-xs text-text-secondary">
          Đối tượng: <span className="font-mono text-text-primary">{targetSummary}</span>
        </p>
        <Textarea
          id="reputation-propose-reason"
          label="Lý do đề xuất"
          required
          maxLength={1000}
          rows={3}
          disabled={busy}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
        />
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </form>
    </Modal>
  )
}
