import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import type { AccountRow, StaffAccount } from "../api/staff"
import {
  staffKeys,
  useLockStaffAccount,
  useUnlockStaffAccount,
} from "../hooks/use-staff"
import { staffErrorMessage, staffRoleLabel } from "../lib/presentation"

export type StaffLockMode = "lock" | "unlock"

interface StaffLockDialogProps {
  open: boolean
  mode: StaffLockMode
  account: AccountRow | null
  onOpenChange: (open: boolean) => void
  onCompleted: (account: StaffAccount, mode: StaffLockMode) => void
}

const MIN_REASON_LENGTH = 10
const MAX_REASON_LENGTH = 1000

export function StaffLockDialog({
  open,
  mode,
  account,
  onOpenChange,
  onCompleted,
}: StaffLockDialogProps) {
  const qc = useQueryClient()
  const lockMutation = useLockStaffAccount()
  const unlockMutation = useUnlockStaffAccount()

  const [reason, setReason] = useState("")
  const [reasonError, setReasonError] = useState<string | undefined>(undefined)
  const [submitError, setSubmitError] = useState<string | null>(null)

  const pending = lockMutation.isPending || unlockMutation.isPending
  const submitKey = useIdempotentKey(
    `${mode}|${account?.userId ?? ""}|${reason.trim()}`
  )

  useEffect(() => {
    if (!open) {
      setReason("")
      setReasonError(undefined)
      setSubmitError(null)
      submitKey.reset()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, mode, account?.userId])

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!account || pending) return
    setSubmitError(null)

    const trimmed = reason.trim()
    if (trimmed.length < MIN_REASON_LENGTH || trimmed.length > MAX_REASON_LENGTH) {
      setReasonError("Lý do cần từ 10 đến 1.000 ký tự.")
      return
    }
    setReasonError(undefined)

    try {
      const payload = {
        userId: account.userId,
        body: { reason: trimmed },
        idempotencyKey: submitKey.getKey(),
      }
      const updated =
        mode === "lock"
          ? await lockMutation.mutateAsync(payload)
          : await unlockMutation.mutateAsync(payload)
      submitKey.reset()
      onCompleted(updated, mode)
      onOpenChange(false)
    } catch (failure) {
      if (parseApiError(failure).status === 409) {
        void qc.invalidateQueries({ queryKey: staffKeys.all })
      }
      setSubmitError(staffErrorMessage(failure))
    }
  }

  const isLock = mode === "lock"
  const title = isLock
    ? "Khoá tài khoản nhân viên"
    : "Mở khoá tài khoản nhân viên"

  return (
    <Modal
      open={open}
      onOpenChange={onOpenChange}
      size="md"
      title={title}
      titleClassName={isLock ? "text-danger" : undefined}
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={pending}
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="submit"
            form="staff-lock-form"
            variant={isLock ? "destructive-solid" : "default"}
            disabled={pending}
            className="w-full sm:w-auto"
          >
            <span>
              {pending
                ? "Đang xử lý…"
                : isLock
                  ? "Khoá tài khoản"
                  : "Mở khoá tài khoản"}
            </span>
          </Button>
        </div>
      }
    >
      <form
        id="staff-lock-form"
        onSubmit={(event) => void handleSubmit(event)}
        className="space-y-4"
        noValidate
      >
        {account ? (
          <div className="rounded-md bg-surface-subtle p-4 text-body-sm text-text-primary">
            <p className="font-semibold">{account.organizationName}</p>
            <p className="text-caption text-text-secondary">
              {staffRoleLabel(account.role)}
            </p>
          </div>
        ) : null}

        {isLock ? (
          <Banner variant="danger">
            Khoá tài khoản sẽ đăng xuất người này khỏi mọi thiết bị, huỷ các đề
            xuất đang chờ duyệt và phân công lại các ca giám định đang mở. Mở
            khoá sau này không khôi phục các việc đã huỷ hoặc đã chuyển.
          </Banner>
        ) : (
          <Banner variant="info">
            Mở khoá cho phép nhân viên đăng nhập trở lại, nhưng không khôi phục
            các đề xuất đã huỷ hoặc các ca giám định đã phân công lại khi bị
            khoá.
          </Banner>
        )}

        {submitError ? (
          <Banner role="alert" variant="danger">
            {submitError}
          </Banner>
        ) : null}

        <Textarea
          id="staff-lock-reason"
          label={isLock ? "Lý do khoá tài khoản" : "Lý do mở khoá tài khoản"}
          required
          rows={4}
          maxLength={MAX_REASON_LENGTH}
          placeholder={
            isLock
              ? "Ví dụ: Nhân sự đã nghỉ việc từ ngày 23/12/2026, thu hồi quyền truy cập."
              : "Ví dụ: Đã xác minh tài khoản an toàn và cấp lại quyền làm việc."
          }
          value={reason}
          disabled={pending}
          error={reasonError}
          onChange={(event) => {
            setReason(event.target.value)
            if (reasonError) setReasonError(undefined)
          }}
        />
        <p className="text-caption text-text-muted">
          Bắt buộc nhập từ 10 đến 1.000 ký tự để ghi nhận vào nhật ký kiểm toán.
        </p>
      </form>
    </Modal>
  )
}
