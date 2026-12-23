import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import type { AccountRow, StaffAccount } from "../api/staff"
import { staffKeys, useSetInspectorLicence } from "../hooks/use-staff"
import {
  parseLicenceExpiryDate,
  staffErrorMessage,
} from "../lib/presentation"

interface InspectorLicenceDialogProps {
  open: boolean
  account: AccountRow | null
  onOpenChange: (open: boolean) => void
  onSaved: (account: StaffAccount) => void
}

const MAX_REASON_LENGTH = 1000

export function InspectorLicenceDialog({
  open,
  account,
  onOpenChange,
  onSaved,
}: InspectorLicenceDialogProps) {
  const qc = useQueryClient()
  const saveLicence = useSetInspectorLicence()

  const [noExpiry, setNoExpiry] = useState(false)
  const [expiryDate, setExpiryDate] = useState("")
  const [reason, setReason] = useState("")
  const [dateError, setDateError] = useState<string | undefined>(undefined)
  const [reasonError, setReasonError] = useState<string | undefined>(undefined)
  const [submitError, setSubmitError] = useState<string | null>(null)

  const submitKey = useIdempotentKey(
    `${account?.userId ?? ""}|${noExpiry ? "null" : expiryDate}|${reason.trim()}`
  )

  useEffect(() => {
    if (!open) {
      setNoExpiry(false)
      setExpiryDate("")
      setReason("")
      setDateError(undefined)
      setReasonError(undefined)
      setSubmitError(null)
      submitKey.reset()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, account?.userId])

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!account || saveLicence.isPending) return
    setSubmitError(null)
    setDateError(undefined)
    setReasonError(undefined)

    const trimmedReason = reason.trim()
    if (trimmedReason.length > MAX_REASON_LENGTH) {
      setReasonError("Lý do tối đa 1.000 ký tự.")
      return
    }

    let authorizationExpiresAt: string | null = null
    if (!noExpiry) {
      const parsed = parseLicenceExpiryDate(expiryDate)
      if ("error" in parsed) {
        setDateError(parsed.error)
        return
      }
      authorizationExpiresAt = parsed.value
    }

    try {
      const saved = await saveLicence.mutateAsync({
        userId: account.userId,
        body: {
          authorizationExpiresAt,
          reason: trimmedReason || undefined,
        },
        idempotencyKey: submitKey.getKey(),
      })
      submitKey.reset()
      onSaved(saved)
      onOpenChange(false)
    } catch (failure) {
      if (parseApiError(failure).status === 409) {
        void qc.invalidateQueries({ queryKey: staffKeys.all })
      }
      setSubmitError(staffErrorMessage(failure))
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={onOpenChange}
      size="md"
      title="Nhập hạn giấy phép giám định"
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={saveLicence.isPending}
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="submit"
            form="inspector-licence-form"
            disabled={saveLicence.isPending}
            className="w-full sm:w-auto"
          >
            <span>
              {saveLicence.isPending ? "Đang lưu…" : "Lưu hạn giấy phép"}
            </span>
          </Button>
        </div>
      }
    >
      <form
        id="inspector-licence-form"
        onSubmit={(event) => void handleSubmit(event)}
        className="space-y-4"
        noValidate
      >
        {account ? (
          <div className="rounded-md bg-surface-subtle p-4 text-body-sm text-text-primary">
            <p className="font-semibold">{account.organizationName}</p>
            <p className="text-caption text-text-secondary">Giám định viên</p>
          </div>
        ) : null}

        <Banner variant="info">
          Đối chiếu hạn trên giấy phép giám định thực tế. Chỉ chọn không có thời
          hạn khi giấy phép không ghi ngày hết hạn.
        </Banner>

        {submitError ? (
          <Banner role="alert" variant="danger">
            {submitError}
          </Banner>
        ) : null}

        <Checkbox
          checked={noExpiry}
          disabled={saveLicence.isPending}
          onCheckedChange={(checked) => {
            setNoExpiry(Boolean(checked))
            setDateError(undefined)
          }}
          label="Giấy phép không có thời hạn"
        />

        {!noExpiry ? (
          <TextInput
            id="inspector-licence-expiry"
            type="date"
            label="Ngày hết hạn giấy phép (giờ Việt Nam)"
            required
            value={expiryDate}
            disabled={saveLicence.isPending}
            error={dateError}
            onChange={(event) => {
              setExpiryDate(event.target.value)
              if (dateError) setDateError(undefined)
            }}
          />
        ) : null}

        <Textarea
          id="inspector-licence-reason"
          label="Lý do hoặc ghi chú đối chiếu (không bắt buộc)"
          rows={3}
          maxLength={MAX_REASON_LENGTH}
          placeholder="Ví dụ: Đã đối chiếu chứng chỉ hành nghề số 124/GP-GĐ."
          value={reason}
          disabled={saveLicence.isPending}
          error={reasonError}
          onChange={(event) => {
            setReason(event.target.value)
            if (reasonError) setReasonError(undefined)
          }}
        />
      </form>
    </Modal>
  )
}
