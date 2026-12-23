import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { applyServerFieldErrors, parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import {
  creatableStaffRoles,
  type CreatableStaffRole,
  type StaffAccount,
} from "../api/staff"
import { staffKeys, useCreateStaffAccount } from "../hooks/use-staff"
import { staffErrorMessage, staffRoleLabel } from "../lib/presentation"

interface CreateStaffDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  onCreated: (account: StaffAccount) => void
}

const ROLE_OPTIONS = creatableStaffRoles.map((role) => ({
  value: role,
  label: staffRoleLabel(role),
}))

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

type FieldKey = "email" | "displayName" | "role"

export function CreateStaffDialog({
  open,
  onOpenChange,
  onCreated,
}: CreateStaffDialogProps) {
  const qc = useQueryClient()
  const create = useCreateStaffAccount()

  const [email, setEmail] = useState("")
  const [displayName, setDisplayName] = useState("")
  const [role, setRole] = useState<CreatableStaffRole>("OPERATOR")
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<FieldKey, string>>>({})
  const [submitError, setSubmitError] = useState<string | null>(null)

  const submitKey = useIdempotentKey(
    `${email.trim().toLowerCase()}|${displayName.trim()}|${role}`
  )

  useEffect(() => {
    if (!open) {
      setEmail("")
      setDisplayName("")
      setRole("OPERATOR")
      setFieldErrors({})
      setSubmitError(null)
      submitKey.reset()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open])

  function validate(): boolean {
    const next: Partial<Record<FieldKey, string>> = {}
    const trimmedEmail = email.trim()
    const trimmedName = displayName.trim()

    if (!trimmedEmail || !EMAIL_PATTERN.test(trimmedEmail)) {
      next.email = "Vui lòng nhập địa chỉ email hợp lệ."
    }
    if (trimmedName.length < 2 || trimmedName.length > 120) {
      next.displayName = "Tên hiển thị cần từ 2 đến 120 ký tự."
    }
    setFieldErrors(next)
    return Object.keys(next).length === 0
  }

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setSubmitError(null)
    if (!validate() || create.isPending) return

    try {
      const created = await create.mutateAsync({
        body: {
          email: email.trim(),
          displayName: displayName.trim(),
          role,
        },
        idempotencyKey: submitKey.getKey(),
      })
      submitKey.reset()
      onCreated(created)
      onOpenChange(false)
    } catch (failure) {
      const parsed = parseApiError(failure)
      if (parsed.status === 409) {
        void qc.invalidateQueries({ queryKey: staffKeys.all })
      }
      applyServerFieldErrors<FieldKey>(
        failure,
        (field, err) =>
          setFieldErrors((prev) => ({ ...prev, [field]: err.message })),
        ["email", "displayName", "role"],
        {
          email: "Email chưa hợp lệ.",
          displayName: "Tên hiển thị cần từ 2 đến 120 ký tự.",
          role: "Vai trò không hợp lệ.",
        }
      )
      setSubmitError(staffErrorMessage(failure))
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={onOpenChange}
      size="md"
      title="Tạo tài khoản nhân viên"
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={create.isPending}
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="submit"
            form="create-staff-form"
            disabled={create.isPending}
            className="w-full sm:w-auto"
          >
            <span>{create.isPending ? "Đang tạo…" : "Tạo tài khoản"}</span>
          </Button>
        </div>
      }
    >
      <form
        id="create-staff-form"
        onSubmit={(event) => void handleSubmit(event)}
        className="space-y-4"
        noValidate
      >
        <Banner variant="info">
          Vai trò không đổi được sau khi tạo. Người dùng nhận email để tự đặt
          mật khẩu.
        </Banner>

        {role === "INSPECTOR" ? (
          <Banner variant="warning">
            Giám định viên chỉ được phân việc sau khi bộ phận vận hành nhập hạn
            giấy phép.
          </Banner>
        ) : null}

        {submitError ? (
          <Banner role="alert" variant="danger">
            {submitError}
          </Banner>
        ) : null}

        <TextInput
          id="staff-email"
          type="email"
          label="Email"
          required
          placeholder="nhanvien@agricontract.vn"
          value={email}
          disabled={create.isPending}
          error={fieldErrors.email}
          onChange={(event) => {
            setEmail(event.target.value)
            if (fieldErrors.email) {
              setFieldErrors((prev) => ({ ...prev, email: undefined }))
            }
          }}
        />

        <TextInput
          id="staff-display-name"
          label="Tên hiển thị"
          required
          placeholder="Nguyễn Minh An"
          maxLength={120}
          value={displayName}
          disabled={create.isPending}
          error={fieldErrors.displayName}
          onChange={(event) => {
            setDisplayName(event.target.value)
            if (fieldErrors.displayName) {
              setFieldErrors((prev) => ({ ...prev, displayName: undefined }))
            }
          }}
        />

        <SelectDropdown
          id="staff-role"
          label="Vai trò"
          required
          options={ROLE_OPTIONS}
          value={role}
          disabled={create.isPending}
          error={fieldErrors.role}
          onChange={(value) => {
            if (value) setRole(value as CreatableStaffRole)
          }}
        />
      </form>
    </Modal>
  )
}
