import { useState, type FormEvent } from "react"
import { z } from "zod"

import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  assignableRoles,
  assignUserRole,
  kycErrorMessage,
  type AdminUserProfile,
  type AssignableRole,
} from "../api/kyc"

const ROLE_LABELS: Record<AssignableRole, string> = {
  BUYER: "Bên mua (BUYER)",
  SELLER: "Bên bán (SELLER)",
  INSPECTOR: "Giám định viên (INSPECTOR)",
  OPERATOR: "Điều phối vận hành (OPERATOR)",
  ARBITRATOR: "Trọng tài phân xử (ARBITRATOR)",
  ADMIN: "Quản trị hệ thống (ADMIN)",
}

export function AssignUserRoleForm() {
  const toast = useToast()
  const [userId, setUserId] = useState("")
  const [role, setRole] = useState<AssignableRole>("OPERATOR")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [updated, setUpdated] = useState<AdminUserProfile | null>(null)

  const trimmedId = userId.trim().toLowerCase()
  const validId = z.uuid().safeParse(trimmedId).success

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (!validId || busy) return
    setBusy(true)
    setError("")
    setUpdated(null)
    try {
      const result = await assignUserRole(trimmedId, role)
      setUpdated(result)
      toast.add({
        title: `Đã gán vai trò ${ROLE_LABELS[role]}.`,
        type: "success",
      })
    } catch (failure) {
      setError(kycErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
      onSubmit={(e) => void handleSubmit(e)}
    >
      <TextInput
        id="assign-role-user-id"
        label="Mã người dùng (UUID)"
        placeholder="00000000-0000-0000-0000-000000000000"
        className="font-mono text-caption sm:text-meta"
        value={userId}
        onChange={(e) => {
          setUserId(e.target.value)
          setError("")
          setUpdated(null)
        }}
        error={userId && !validId ? "Nhập mã người dùng (UUID) hợp lệ." : undefined}
        required
        disabled={busy}
      />

      <SelectDropdown
        id="assign-role-select"
        label="Vai trò mới"
        value={role}
        onChange={(v) => {
          if (v) setRole(v as AssignableRole)
        }}
        options={assignableRoles.map((r) => ({
          value: r,
          label: ROLE_LABELS[r],
        }))}
        disabled={busy}
      />

      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}

      {updated ? (
        <Banner variant="success" role="status">
          {`Đã cập nhật vai trò cho ${updated.organizationName ?? updated.userId} thành ${updated.role ?? role}.`}
        </Banner>
      ) : null}

      <Button type="submit" disabled={!validId || busy}>
        <span>{busy ? "Đang cập nhật…" : "Cập nhật vai trò"}</span>
      </Button>
    </form>
  )
}
