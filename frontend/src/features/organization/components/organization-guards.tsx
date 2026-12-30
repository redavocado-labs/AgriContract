import type { ReactNode } from "react"
import { Navigate, Outlet, useLocation } from "react-router-dom"
import { TermsOfUseGate } from "@/features/consents"
import { useAuthStore } from "@/shared/auth/auth-store"
import { AppLogoutButton, AppShell, buildAppNavItems } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { useOrganizationProfile } from "../hooks/use-organization-profile"
import { useOrganizationPermissions } from "../hooks/use-organization-permissions"
import { ProfileError, ProfileLoading } from "./profile-state"

// Mounted inside Phase B RequireAuth. Only trading parties (BUYER / SELLER)
// require an organization profile and the terms of use in force (D136);
// internal staff roles pass straight through.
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
        accountSlot={<AppLogoutButton />}
      >
        <ProfileError
          error={profile.error}
          retry={() => void profile.refetch()}
        />
      </AppShell>
    )
  if (profile.data === null) return <Navigate to="/onboarding" replace />
  return (
    <TermsOfUseGate
      renderBlocked={(prompt) => (
        <AppShell
          items={buildAppNavItems(roles, pathname)}
          accountSlot={<AppLogoutButton />}
        >
          {prompt}
        </AppShell>
      )}
    >
      <Outlet />
    </TermsOfUseGate>
  )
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
