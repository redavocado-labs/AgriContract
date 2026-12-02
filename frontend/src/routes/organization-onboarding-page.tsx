import { Navigate } from "react-router-dom"
import { OrganizationForm } from "@/features/organization/components/organization-form"
import {
  ProfileError,
  ProfileLoading,
} from "@/features/organization/components/profile-state"
import { useOrganizationProfile } from "@/features/organization/hooks/use-organization-profile"
import { PublicHeader } from "@/routes/layouts/public-header"
import { useAuthStore } from "@/shared/auth/auth-store"
import { PublicShell } from "@/shared/layout"
import { PageHeader } from "@/shared/ui/page-header"

function staffHomePath(roles: readonly string[]): string {
  if (roles.includes("OPERATOR")) return "/operations"
  if (roles.includes("ADMIN")) return "/admin/audit"
  if (roles.includes("ARBITRATOR")) return "/disputes"
  if (roles.includes("INSPECTOR")) return "/inspections"
  return "/account"
}

export function OrganizationOnboardingPage() {
  const { roles } = useAuthStore()
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const profile = useOrganizationProfile()

  if (!isParty) return <Navigate to={staffHomePath(roles)} replace />
  if (profile.data) return <Navigate to="/account" replace />
  return (
    <PublicShell header={<PublicHeader />}>
      <title>Hoàn tất hồ sơ doanh nghiệp — AgriContract</title>
      <div className="mx-auto w-full max-w-(--container-form) space-y-6">
        <PageHeader
          title="Hoàn tất hồ sơ doanh nghiệp"
          subtitle="Bổ sung thông tin tổ chức để gửi hồ sơ xác minh."
        />
        {profile.isPending ? (
          <ProfileLoading />
        ) : profile.isError ? (
          <ProfileError
            error={profile.error}
            retry={() => void profile.refetch()}
          />
        ) : profile.data === null ? (
          <OrganizationForm />
        ) : null}
      </div>
    </PublicShell>
  )
}
