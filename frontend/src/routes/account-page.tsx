import { useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { ROLE_LABELS, useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { useFreshLogin } from "@/features/auth/hooks/use-fresh-login"
import { ConsentSettingsPanel } from "@/features/consents"
import { EscrowStatementCard } from "@/features/escrow/components/escrow-statement-card"
import { KycDocumentsPanel } from "@/features/kyc"
import { organizationProfileKey } from "@/features/organization"
import { SellerCreditExportCard } from "@/features/reputation"
import { useOrganizationProfile } from "@/features/organization/hooks/use-organization-profile"
import { OrganizationProfile } from "@/features/organization/components/organization-profile"
import { EmailVerification } from "@/features/organization/components/email-verification"
import {
  ProfileError,
  ProfileLoading,
} from "@/features/organization/components/profile-state"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { PageHeader } from "@/shared/ui/page-header"

export function AccountPage() {
  const { authTime, email, roles, userId } = useAuthStore()
  const queryClient = useQueryClient()
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const profile = useOrganizationProfile()
  const { ensureFreshLogin, pendingIntent, consumeIntent } = useFreshLogin()
  const [confirmed, setConfirmed] = useState(false)
  const [error, setError] = useState(false)

  const roleLabels = roles
    .map((role) => ROLE_LABELS[role as AppRole] ?? role)
    .join(" · ")

  return (
    <AppPageShell>
      <title>
        {isParty
          ? "Hồ sơ doanh nghiệp — AgriContract"
          : "Tài khoản & bảo mật — AgriContract"}
      </title>
      <PageHeader
        title={isParty ? "Hồ sơ doanh nghiệp" : "Tài khoản & bảo mật"}
        subtitle={
          isParty
            ? profile.data?.organizationName ||
              "Thông tin hồ sơ pháp lý, email nhận OTP và bảo mật tài khoản."
            : "Thông tin tài khoản nội bộ và xác thực phiên đăng nhập."
        }
      />

      {isParty && profile.isPending && <ProfileLoading />}
      {isParty && profile.isError && (
        <ProfileError
          error={profile.error}
          retry={() => void profile.refetch()}
        />
      )}

      <TwoColumn
        aside={
          <>
            {isParty && profile.data && (
              <EmailVerification profile={profile.data} />
            )}
            {isParty && profile.data ? (
              <KycDocumentsPanel
                verificationStatus={profile.data.verificationStatus ?? null}
                onProfileChanged={() => {
                  void queryClient.invalidateQueries({
                    queryKey: organizationProfileKey(userId),
                  })
                }}
              />
            ) : null}
            <section
              id="account-security"
              className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-5"
            >
              <div className="space-y-1">
                <h2 className="text-h3 font-bold text-text-primary">
                  Bảo mật tài khoản
                </h2>
                <p className="text-caption text-text-secondary">
                  Xác thực lại phiên đăng nhập khi cần thực hiện thao tác ký hoặc
                  duyệt quan trọng.
                </p>
              </div>
              {!authTime && (
                <Banner variant="warning">
                  Phiên hiện tại thiếu thời điểm xác thực. Cần đăng nhập lại
                  trước thao tác yêu cầu xác thực mới.
                </Banner>
              )}
              {pendingIntent?.action === "confirm-session" ? (
                <Banner
                  variant="success"
                  actionLabel="Hoàn tất"
                  onAction={() => {
                    consumeIntent("confirm-session")
                    setConfirmed(true)
                  }}
                >
                  Đã xác thực lại. Bạn có thể tiếp tục bước xác nhận phiên.
                </Banner>
              ) : (
                <Button
                  className="w-full"
                  variant="outline"
                  onClick={() =>
                    void ensureFreshLogin(
                      { action: "confirm-session", step: "confirm" },
                      true
                    ).catch(() => setError(true))
                  }
                >
                  <span>Xác thực lại</span>
                </Button>
              )}
              {confirmed && (
                <p role="status" className="text-meta text-success">
                  Đã hoàn tất xác nhận phiên đăng nhập.
                </p>
              )}
              {error && (
                <Banner variant="danger">
                  Không thể xác thực lại. Vui lòng thử lại.
                </Banner>
              )}
            </section>
          </>
        }
      >
        {isParty ? (
          <>
            {profile.data && <OrganizationProfile profile={profile.data} />}
            <EscrowStatementCard />
            {roles.includes("SELLER") ? <SellerCreditExportCard /> : null}
            <ConsentSettingsPanel />
          </>
        ) : (
          <section className="space-y-3 rounded-lg border border-border bg-surface p-5 sm:p-6">
            <h2 className="text-h3 font-bold text-text-primary">
              Thông tin tài khoản nội bộ
            </h2>
            <KeyValueList
              layout="stacked"
              variant="plain"
              items={[
                { label: "Email đăng nhập", value: email || "Chưa có thông tin" },
                { label: "Vai trò hệ thống", value: roleLabels || "Chưa phân quyền" },
              ]}
            />
          </section>
        )}
      </TwoColumn>
    </AppPageShell>
  )
}
