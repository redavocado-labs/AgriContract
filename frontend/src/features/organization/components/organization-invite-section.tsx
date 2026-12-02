import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { OrgInvitation } from "../api/organizations"
import {
  useCancelInvitation,
  useInviteMember,
} from "../hooks/use-organizations"
import { ORG_PERMISSION_LABEL } from "../lib/org-presentation"

interface OrganizationInviteSectionProps {
  canGrantAdministerOnInvite: boolean
  pendingInvitations: OrgInvitation[]
}

export function OrganizationInviteSection({
  canGrantAdministerOnInvite,
  pendingInvitations,
}: OrganizationInviteSectionProps) {
  const toast = useToast()
  const [inviteEmail, setInviteEmail] = useState("")
  const [grantAdmin, setGrantAdmin] = useState(false)
  const inviteMutation = useInviteMember()
  const cancelInviteMutation = useCancelInvitation()

  async function handleInvite(event: React.FormEvent) {
    event.preventDefault()
    const email = inviteEmail.trim()
    if (!email) return
    const permissions: ("TRADE" | "ADMINISTER")[] = grantAdmin
      ? ["TRADE", "ADMINISTER"]
      : ["TRADE"]
    try {
      await inviteMutation.mutateAsync({ email, permissions })
      setInviteEmail("")
      setGrantAdmin(false)
      toast.add({
        title: `Đã gửi lời mời tới ${email} (hạn 7 ngày)`,
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <div className="space-y-1">
        <h2 className="text-h2 font-bold text-text-primary">
          Mời thành viên mới
        </h2>
        <p className="text-caption text-text-secondary">
          Lời mời có hiệu lực 7 ngày và chỉ cấp quyền Giao dịch (hoặc Quản trị nếu đại diện pháp luật mời). Quyền Ký luôn phải nộp giấy uỷ quyền riêng.
        </p>
      </div>

      <form onSubmit={(event) => void handleInvite(event)} className="space-y-3">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start">
          <div className="flex-1">
            <TextInput
              id="invite-member-email"
              label="Email người được mời"
              type="email"
              required
              placeholder="nhanvien@congty.vn"
              value={inviteEmail}
              onChange={(event) => setInviteEmail(event.target.value)}
            />
          </div>
          <Button
            type="submit"
            size="lg"
            disabled={inviteMutation.isPending}
            className="w-full sm:mt-7 sm:w-auto"
          >
            <span>
              {inviteMutation.isPending ? "Đang gửi…" : "Gửi lời mời"}
            </span>
          </Button>
        </div>

        {canGrantAdministerOnInvite ? (
          <Checkbox
            id="invite-grant-admin"
            checked={grantAdmin}
            onCheckedChange={(checked) => setGrantAdmin(Boolean(checked))}
            label="Cấp kèm quyền Quản trị thành viên"
          />
        ) : null}
      </form>

      {pendingInvitations.length > 0 ? (
        <div className="space-y-2 pt-2">
          <div className="text-caption font-semibold text-text-secondary">
            Lời mời đang chờ chấp nhận
          </div>
          <div className="divide-y divide-border-soft rounded-md border border-border-soft">
            {pendingInvitations.map((inv) => (
              <div
                key={inv.invitationId}
                className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-caption"
              >
                <div className="space-y-0.5">
                  <div className="font-semibold text-text-primary">
                    {inv.email}
                  </div>
                  <div className="text-text-muted">
                    {`Hết hạn ${vietnamTime(inv.expiresAt.slice(0, 10))} · ${inv.permissions.map((p) => ORG_PERMISSION_LABEL[p]).join(", ")}`}
                  </div>
                </div>
                <Button
                  type="button"
                  variant="outline"
                  disabled={cancelInviteMutation.isPending}
                  onClick={() =>
                    void cancelInviteMutation.mutateAsync(inv.invitationId)
                  }
                >
                  <span>Huỷ lời mời</span>
                </Button>
              </div>
            ))}
          </div>
        </div>
      ) : null}
    </section>
  )
}
