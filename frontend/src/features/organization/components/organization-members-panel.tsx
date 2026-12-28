import { useState } from "react"

import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { DropdownMenu, type DropdownMenuItem } from "@/shared/ui/dropdown-menu"
import { EmptyState } from "@/shared/ui/empty-state"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type {
  MyOrganization,
  OrgInvitation,
  OrgMember,
} from "../api/organizations"
import {
  useRemoveMember,
  useRevokeMemberAuthorization,
  useToggleMemberTrade,
} from "../hooks/use-organizations"
import {
  getMemberRowActions,
  getOrgAvailableActions,
} from "../lib/org-available-actions"
import { ORG_PERMISSION_LABEL, organizationError } from "../lib/org-presentation"
import { OrganizationInviteSection } from "./organization-invite-section"
import { RevokeAuthorizationModal } from "./revoke-authorization-modal"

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
  const orgActions = getOrgAvailableActions(organization)
  const toggleTradeMutation = useToggleMemberTrade()
  const revokeAuthMutation = useRevokeMemberAuthorization()
  const removeMutation = useRemoveMember()
  const [revokeTarget, setRevokeTarget] = useState<OrgMember | null>(null)

  const pendingInvitations = invitations.filter((i) => i.status === "PENDING")

  return (
    <div className="space-y-6">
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
              plain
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
                    void toggleTradeMutation
                      .mutateAsync({
                        userId: member.userId,
                        granted: !hasTrade,
                      })
                      .catch((err) => {
                        toast.add({ title: organizationError(err), type: "error" })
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
                    setRevokeTarget(member)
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
                    void removeMutation
                      .mutateAsync(member.userId)
                      .catch((err) => {
                        toast.add({ title: organizationError(err), type: "error" })
                      })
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
                        <p className="text-caption break-all text-text-secondary">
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
                      </div>
                      {member.authorizationExpiresAt ? (
                        <p className="text-caption text-text-muted">
                          {`Hạn uỷ quyền ${vietnamTime(member.authorizationExpiresAt.slice(0, 10))}`}
                        </p>
                      ) : null}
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

      {orgActions.canManageMembers ? (
        <OrganizationInviteSection
          canGrantAdministerOnInvite={orgActions.canGrantAdministerOnInvite}
          pendingInvitations={pendingInvitations}
        />
      ) : (
        <Banner variant="info">
          Bạn không có quyền Quản trị nên chỉ xem được danh sách thành viên. Liên hệ Đại diện pháp luật hoặc Quản trị viên tổ chức nếu cần thay đổi quyền.
        </Banner>
      )}
      <RevokeAuthorizationModal
        member={revokeTarget}
        pending={revokeAuthMutation.isPending}
        onClose={() => setRevokeTarget(null)}
        onSubmit={async (payload) => {
          try {
            await revokeAuthMutation.mutateAsync(payload)
            setRevokeTarget(null)
            toast.add({
              title: "Đã thu hồi uỷ quyền thành công.",
              type: "success",
            })
          } catch (err) {
            toast.add({ title: organizationError(err), type: "error" })
          }
        }}
      />
    </div>
  )
}
