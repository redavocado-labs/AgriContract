import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { DropdownMenu, type DropdownMenuItem } from "@/shared/ui/dropdown-menu"
import { EmptyState } from "@/shared/ui/empty-state"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type {
  MyOrganization,
  OrgInvitation,
  OrgMember,
} from "../api/organizations"
import {
  useCancelInvitation,
  useInviteMember,
  useRemoveMember,
  useRevokeMemberAuthorization,
  useToggleMemberTrade,
} from "../hooks/use-organizations"
import {
  getMemberRowActions,
  getOrgAvailableActions,
} from "../lib/org-available-actions"
import { ORG_PERMISSION_LABEL } from "../lib/org-presentation"

interface OrganizationMembersPanelProps {
  organization: MyOrganization
  members: OrgMember[]
  invitations: OrgInvitation[]
}

export function OrganizationMembersPanel({
  organization,
  members,
  invitations,
}: OrganizationMembersPanelProps) {
  const { userId } = useAuthStore()
  const toast = useToast()
  const [inviteEmail, setInviteEmail] = useState("")
  const [grantAdmin, setGrantAdmin] = useState(false)

  const orgActions = getOrgAvailableActions(organization)
  const inviteMutation = useInviteMember()
  const cancelInviteMutation = useCancelInvitation()
  const toggleTradeMutation = useToggleMemberTrade()
  const revokeAuthMutation = useRevokeMemberAuthorization()
  const removeMutation = useRemoveMember()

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

  const pendingInvitations = invitations.filter((i) => i.status === "PENDING")

  return (
    <div className="space-y-6">
      {/* Members list */}
      <section className="overflow-hidden rounded-lg border border-border bg-surface">
        <div className="border-b border-border-soft px-5 py-4">
          <h2 className="text-h2 font-bold text-text-primary">
            Thành viên tổ chức
          </h2>
          <p className="text-caption text-text-secondary">
            Mọi thành viên đều xem được hợp đồng và tin nhắn của tổ chức. Quyền ký chỉ cấp qua hồ sơ uỷ quyền được 2 vận hành viên duyệt.
          </p>
        </div>

        {members.length === 0 ? (
          <div className="p-5">
            <EmptyState
              title="Chưa có thành viên nào"
              description="Mời nhân sự tham gia tổ chức để cùng theo dõi giao dịch."
            />
          </div>
        ) : (
          <div className="divide-y divide-border-soft">
            {members.map((member) => {
              const rowActions = getMemberRowActions(
                organization,
                member,
                userId
              )
              const hasTrade = member.permissions.includes("TRADE")
              const initials = member.displayName
                .trim()
                .split(/\s+/)
                .slice(-2)
                .map((part) => part[0] ?? "")
                .join("")
                .toUpperCase()

              const menuItems: DropdownMenuItem[] = []
              if (rowActions.canToggleTrade) {
                menuItems.push({
                  key: "toggle-trade",
                  icon: "swap_horiz",
                  label: hasTrade ? "Tắt quyền giao dịch" : "Bật quyền giao dịch",
                  onSelect: () => {
                    void toggleTradeMutation.mutateAsync({
                      userId: member.userId,
                      enabled: !hasTrade,
                    })
                  },
                })
              }
              if (rowActions.canRevokeAuthorization) {
                menuItems.push({
                  key: "revoke-sign",
                  icon: "key_off",
                  label: "Thu hồi quyền ký",
                  onSelect: () => {
                    void revokeAuthMutation.mutateAsync(member.userId)
                  },
                })
              }
              if (rowActions.canRemove) {
                menuItems.push({
                  key: "remove",
                  icon: "person_remove",
                  label: "Gỡ khỏi tổ chức",
                  danger: true,
                  onSelect: () => {
                    void removeMutation.mutateAsync(member.userId)
                  },
                })
              }

              return (
                <div
                  key={member.userId}
                  className="flex items-start justify-between gap-4 px-5 py-4"
                >
                  <div className="flex min-w-0 items-start gap-3">
                    <div
                      aria-hidden="true"
                      className="flex size-10 shrink-0 items-center justify-center rounded-full bg-surface-muted text-caption font-semibold text-text-secondary"
                    >
                      {initials}
                    </div>
                    <div className="min-w-0 space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-h3 font-bold text-text-primary">
                          {member.displayName}
                        </span>
                        {member.isLegalRepresentative ? (
                          <StatusBadge variant="info">
                            Đại diện pháp luật
                          </StatusBadge>
                        ) : null}
                        {member.suspended ? (
                          <StatusBadge variant="danger">Đình chỉ</StatusBadge>
                        ) : null}
                      </div>
                      {member.email ? (
                        <p className="truncate text-caption text-text-secondary">
                          {member.email}
                        </p>
                      ) : null}
                      <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                        {member.permissions.map((perm) => (
                          <StatusBadge
                            key={perm}
                            variant={perm === "SIGN" ? "locked" : "neutral"}
                          >
                            {ORG_PERMISSION_LABEL[perm]}
                          </StatusBadge>
                        ))}
                        {member.authorizationExpiresAt ? (
                          <span className="text-caption text-text-muted">
                            {`· Hạn uỷ quyền ${vietnamTime(member.authorizationExpiresAt.slice(0, 10))}`}
                          </span>
                        ) : null}
                      </div>
                    </div>
                  </div>

                  {orgActions.canManageMembers && menuItems.length > 0 ? (
                    <div className="shrink-0">
                      <DropdownMenu
                        triggerLabel={`Quản lý thành viên ${member.displayName}`}
                        triggerText="Quản lý"
                        items={menuItems}
                      />
                    </div>
                  ) : null}
                </div>
              )
            })}
          </div>
        )}
      </section>

      {/* Invite form (ADMINISTER / Legal Rep) */}
      {orgActions.canManageMembers ? (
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

            {orgActions.canGrantAdministerOnInvite ? (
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
      ) : (
        <Banner variant="info">
          Bạn không có quyền Quản trị nên chỉ xem được danh sách thành viên. Liên hệ Đại diện pháp luật hoặc Quản trị viên tổ chức nếu cần thay đổi quyền.
        </Banner>
      )}
    </div>
  )
}
