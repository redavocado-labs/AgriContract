import { useState } from "react"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useFreshLogin } from "@/features/auth/hooks/use-fresh-login"
import { EscrowStatementCard } from "@/features/escrow/components/escrow-statement-card"
import { useOrganizationProfile } from "@/features/organization/hooks/use-organization-profile"
import { OrganizationProfile } from "@/features/organization/components/organization-profile"
import { EmailVerification } from "@/features/organization/components/email-verification"
import { OrganizationDocuments } from "@/features/organization/components/organization-documents"
import {
  ProfileError,
  ProfileLoading,
} from "@/features/organization/components/profile-state"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { PageHeader } from "@/shared/ui/page-header"

export function AccountPage() {
  const { authTime, roles } = useAuthStore()
  const profile = useOrganizationProfile()
  const { ensureFreshLogin, pendingIntent, consumeIntent } = useFreshLogin()
  const [confirmed, setConfirmed] = useState(false)
  const [error, setError] = useState(false)
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")

  return (
    <AppPageShell>
      <title>Hồ sơ doanh nghiệp — AgriContract</title>
      <PageHeader
        title="Hồ sơ doanh nghiệp"
        subtitle={
          profile.data?.organizationName ||
          "Thông tin hồ sơ pháp lý, email nhận OTP và bảo mật tài khoản."
        }
      />

      {profile.isPending && <ProfileLoading />}
      {profile.isError && (
        <ProfileError
          error={profile.error}
          retry={() => void profile.refetch()}
        />
      )}
      {profile.data && <OrganizationProfile profile={profile.data} />}
      {profile.data && <EmailVerification profile={profile.data} />}
      <OrganizationDocuments />
      {isParty ? <EscrowStatementCard /> : null}

      <section
        id="account-security"
        className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
      >
        <h2 className="text-h3 font-bold text-text-primary">Bảo mật tài khoản</h2>
        {!authTime && (
          <Banner variant="warning">
            Phiên hiện tại thiếu thời điểm xác thực. Cần đăng nhập lại trước
            thao tác yêu cầu xác thực mới.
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
            className="self-start"
            variant="outline"
            onClick={() =>
              void ensureFreshLogin(
                { action: "confirm-session", step: "confirm" },
                true
              ).catch(() => setError(true))
            }
          >
            Xác thực lại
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
    </AppPageShell>
  )
}
