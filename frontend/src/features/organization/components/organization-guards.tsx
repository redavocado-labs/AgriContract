import type { ReactNode } from "react"
import { Navigate, Outlet } from "react-router-dom"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useOrganizationProfile } from "../hooks/use-organization-profile"
import { useOrganizationPermissions } from "../hooks/use-organization-permissions"
import { ProfileError, ProfileLoading } from "./profile-state"
import { Banner } from "@/shared/ui/banner"

// Mounted inside Phase B RequireAuth. Only trading parties (BUYER / SELLER)
// require an organization profile; internal staff roles pass straight through.
export function RequireOrganizationProfile() {
  const { roles } = useAuthStore()
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const profile = useOrganizationProfile()

  if (!isParty) return <Outlet />
  if (profile.isPending)
    return (
      <main className="mx-auto min-h-screen w-full max-w-(--container-app) bg-page-bg px-4 py-8 lg:px-8">
        <ProfileLoading />
      </main>
    )
  if (profile.isError && !profile.data)
    return (
      <main className="mx-auto min-h-screen w-full max-w-(--container-app) bg-page-bg px-4 py-8 lg:px-8">
        <ProfileError
          error={profile.error}
          retry={() => void profile.refetch()}
        />
      </main>
    )
  if (profile.data === null) return <Navigate to="/onboarding" replace />
  return <Outlet />
}

// For future create/sign routes and actions only, never blanket-block read routes.
export function RequireVerifiedOrganization({
  children,
}: {
  children: ReactNode
}) {
  const { canCreateOrSign, profile } = useOrganizationPermissions()
  if (profile.isPending) return <ProfileLoading />
  if (!canCreateOrSign)
    return (
      <Banner variant="warning">
        Chỉ tài khoản có hồ sơ đã xác minh và vai trò phù hợp mới được tạo hoặc
        ký hợp đồng.
      </Banner>
    )
  return children
}
