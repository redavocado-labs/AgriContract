import { useState } from "react"

import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import type {
  OrgMember,
  RevocableOrgPermission,
} from "../api/organizations"

interface RevokeAuthorizationModalProps {
  member: OrgMember | null
  pending: boolean
  onClose: () => void
  onSubmit: (payload: {
    userId: string
    permissions: RevocableOrgPermission[]
    reason: string | null
  }) => Promise<void>
}

const REVOCABLE_PERMISSION_OPTIONS: {
  value: RevocableOrgPermission
  label: string
}[] = [
  { value: "SIGN", label: "Quyền ký hợp đồng" },
  { value: "ADMINISTER", label: "Quyền quản trị tổ chức" },
]

export function RevokeAuthorizationModal({
  member,
  pending,
  onClose,
  onSubmit,
}: RevokeAuthorizationModalProps) {
  const [selected, setSelected] = useState<RevocableOrgPermission[]>([])
  const [reason, setReason] = useState("")

  function handleOpenChange(open: boolean) {
    if (!open) {
      setSelected([])
      setReason("")
      onClose()
    }
  }

  function togglePermission(
    permission: RevocableOrgPermission,
    checked: boolean
  ) {
    setSelected((prev) =>
      checked
        ? Array.from(new Set([...prev, permission]))
        : prev.filter((item) => item !== permission)
    )
  }

  async function handleConfirm() {
    if (!member || selected.length === 0) return
    await onSubmit({
      userId: member.userId,
      permissions: selected,
      reason: reason.trim() || null,
    })
    setSelected([])
    setReason("")
  }

  return (
    <Modal
      open={Boolean(member)}
      onOpenChange={handleOpenChange}
      size="sm"
      title={
        member
          ? `Thu hồi uỷ quyền — ${member.displayName}`
          : "Thu hồi uỷ quyền"
      }
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={pending}
            onClick={() => handleOpenChange(false)}
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            variant="destructive"
            disabled={pending || selected.length === 0}
            onClick={() => void handleConfirm()}
          >
            <span>{pending ? "Đang thu hồi…" : "Xác nhận thu hồi"}</span>
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <p className="text-caption text-text-secondary">
          Chọn ít nhất một quyền cần thu hồi ngay lập tức đối với thành viên này.
        </p>
        <div className="flex flex-col gap-2.5">
          {REVOCABLE_PERMISSION_OPTIONS.map((option) => (
            <Checkbox
              key={option.value}
              label={option.label}
              checked={selected.includes(option.value)}
              onCheckedChange={(checked) =>
                togglePermission(option.value, Boolean(checked))
              }
            />
          ))}
        </div>
        <Textarea
          id="revoke-authorization-reason"
          label="Lý do thu hồi (tuỳ chọn)"
          maxLength={500}
          placeholder="VD: Nhân sự chuyển bộ phận hoặc hết nhu cầu ký thay"
          value={reason}
          onChange={(event) => setReason(event.target.value)}
        />
      </div>
    </Modal>
  )
}
