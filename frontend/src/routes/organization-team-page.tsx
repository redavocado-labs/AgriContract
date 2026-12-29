import {
  ORG_PERMISSION_LABEL,
  ORG_TYPE_LABEL,
  OrganizationMembersPanel,
  orgStatusMeta,
  TaxLookupCard,
  taxMethodLabel,
  taxStatusMeta,
  useAcceptInvitation,
  useDeclineInvitation,
  useMyOrganization,
  useOrgInvitations,
  useOrgMembers,
  useReceivedInvitations,
} from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton, SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

export function OrganizationTeamPage() {
  const orgQuery = useMyOrganization()
  const membersQuery = useOrgMembers(Boolean(orgQuery.data))
  const invitationsQuery = useOrgInvitations(Boolean(orgQuery.data))
  const receivedQuery = useReceivedInvitations()
  const acceptInvite = useAcceptInvitation()
  const declineInvite = useDeclineInvitation()

  const org = orgQuery.data
  const pendingReceived = (receivedQuery.data ?? []).filter(
    (inv) => inv.status === "PENDING"
  )

  return (
    <AppPageShell crumbs={[]}>
      <title>Tổ chức &amp; thành viên — AgriContract</title>

      {orgQuery.isPending ? (
        <div className="space-y-4">
          <Skeleton className="h-12 w-2/3" />
          <SkeletonPanel className="h-64" />
        </div>
      ) : orgQuery.isError ? (
        <ErrorState
          error={orgQuery.error}
          title="Chưa tải được thông tin tổ chức"
          onRetry={() => void orgQuery.refetch()}
        />
      ) : org ? (
        <>
          <PageHeader
            badges={[
              <StatusBadge
                key="status"
                variant={orgStatusMeta(org.status).variant}
              >
                {orgStatusMeta(org.status).label}
              </StatusBadge>,
              <StatusBadge key="role" variant="info">
                {org.tradingRole === "BUYER" ? "Bên mua" : "Bên bán"}
              </StatusBadge>,
            ]}
            title={org.legalName}
            subtitle={`MST ${org.taxCode} · ${ORG_TYPE_LABEL[org.organizationType]}${org.legalRepresentativeName ? ` · Đại diện PL: ${org.legalRepresentativeName}` : ""}`}
          />

          {org.signersInEffect === 0 ? (
            <Banner variant="warning">
              Tổ chức hiện không có thành viên nào còn hiệu lực quyền Ký. Các hợp đồng chờ ký sẽ tạm dừng cho tới khi đại diện pháp luật đăng nhập hoặc nộp hồ sơ uỷ quyền mới.
            </Banner>
          ) : null}

          {pendingReceived.length > 0 ? (
            <section className="space-y-3 rounded-lg border border-info bg-info-tint p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                Lời mời tham gia tổ chức dành cho bạn
              </h2>
              {pendingReceived.map((inv) => (
                <div
                  key={inv.invitationId}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-md bg-surface p-4"
                >
                  <div className="space-y-0.5">
                    <div className="text-h3 font-bold text-text-primary">
                      {inv.organizationName}
                    </div>
                    <div className="text-caption text-text-secondary">
                      {`Quyền: ${inv.permissions.map((p) => ORG_PERMISSION_LABEL[p]).join(", ")} · Hạn ${vietnamTime(inv.expiresAt.slice(0, 10))}`}
                    </div>
                  </div>
                  <div className="flex gap-2">
                    <Button
                      type="button"
                      disabled={acceptInvite.isPending}
                      onClick={() =>
                        void acceptInvite.mutateAsync(inv.invitationId)
                      }
                    >
                      <span>Chấp nhận</span>
                    </Button>
                    <Button
                      type="button"
                      variant="outline"
                      disabled={declineInvite.isPending}
                      onClick={() =>
                        void declineInvite.mutateAsync(inv.invitationId)
                      }
                    >
                      <span>Từ chối</span>
                    </Button>
                  </div>
                </div>
              ))}
            </section>
          ) : null}

          <TwoColumn
            aside={
              <>
                <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
                  <h2 className="text-h2 font-bold text-text-primary">
                    Quyền hiện tại của bạn
                  </h2>
                  <KeyValueList
                    layout="stacked"
                    variant="plain"
                    items={[
                      {
                        label: "Vai trò đại diện",
                        value: org.isLegalRepresentative
                          ? "Đại diện pháp luật"
                          : "Thành viên được mời",
                      },
                      {
                        label: "Quyền hiệu lực",
                        value: org.myPermissions
                          .map((p) => ORG_PERMISSION_LABEL[p])
                          .join(" · "),
                        tone: "primary",
                      },
                      {
                        label: "Số người có quyền ký",
                        value: `${org.signersInEffect} người`,
                        tone: org.signersInEffect > 0 ? "ok" : "warn",
                      },
                    ]}
                  />
                </section>
                <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="text-h2 font-bold text-text-primary">
                      Đối chiếu sổ thuế
                    </h2>
                    {org.taxVerification ? (
                      <StatusBadge
                        variant={
                          taxStatusMeta(org.taxVerification.taxStatus).variant
                        }
                      >
                        {taxStatusMeta(org.taxVerification.taxStatus).label}
                      </StatusBadge>
                    ) : null}
                  </div>
                  {org.taxVerification ? (
                    <KeyValueList
                      layout="stacked"
                      variant="plain"
                      items={[
                        {
                          label: "Mã số thuế",
                          value: org.taxVerification.taxCode,
                        },
                        {
                          label: "Địa chỉ thuế",
                          value:
                            org.taxVerification.address ?? "Chưa cập nhật",
                        },
                        {
                          label: "Phương thức đối chiếu",
                          value: taxMethodLabel(org.taxVerification.method),
                        },
                        {
                          label: "Cập nhật lần cuối",
                          value: vietnamTime(
                            org.taxVerification.checkedAt
                          ).replace(" (giờ Việt Nam)", ""),
                        },
                      ]}
                    />
                  ) : (
                    <p className="text-caption text-text-secondary">
                      Chưa có kết quả đối chiếu sổ thuế cho tổ chức này.
                    </p>
                  )}
                </section>
              </>
            }
          >
            {membersQuery.isPending ? (
              <SkeletonPanel className="h-64" />
            ) : membersQuery.isError ? (
              <ErrorState
                error={membersQuery.error}
                title="Chưa tải được danh sách thành viên"
                onRetry={() => void membersQuery.refetch()}
              />
            ) : (
              <OrganizationMembersPanel
                organization={org}
                members={membersQuery.data ?? []}
                invitations={invitationsQuery.data ?? []}
              />
            )}
          </TwoColumn>
        </>
      ) : (
        <div className="space-y-6">
          <PageHeader
            title="Đăng ký tổ chức"
            subtitle="Tra cứu mã số thuế để xác nhận thông tin pháp nhân trước khi nộp hồ sơ."
          />
          <TaxLookupCard />
        </div>
      )}
    </AppPageShell>
  )
}
