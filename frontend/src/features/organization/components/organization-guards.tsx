import type { ReactNode } from "react"
import { Navigate, Outlet, useLocation } from "react-router-dom"
import { useAuthStore } from "@/shared/auth/auth-store"
import { logout } from "@/shared/auth/keycloak"
import { AppShell, buildAppNavItems } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { useOrganizationProfile } from "../hooks/use-organization-profile"
import { useOrganizationPermissions } from "../hooks/use-organization-permissions"
import { ProfileError, ProfileLoading } from "./profile-state"

// Mounted inside Phase B RequireAuth. Only trading parties (BUYER / SELLER)
// require an organization profile; internal staff roles pass straight through.
export function RequireOrganizationProfile() {
  const { roles } = useAuthStore()
  const { pathname } = useLocation()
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
      <AppShell
        items={buildAppNavItems(roles, pathname)}
        accountSlot={
          <Button
            type="button"
            variant="outline"
            aria-label="Đăng xuất"
            className="gap-2 px-3 lg:w-full"
            onClick={() => void logout()}
          >
            <span className="ms text-lg" aria-hidden="true">
              logout
            </span>
            <span className="hidden sm:inline">Đăng xuất</span>
          </Button>
        }
      >
        <ProfileError
          error={profile.error}
          retry={() => void profile.refetch()}
        />
      </AppShell>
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
