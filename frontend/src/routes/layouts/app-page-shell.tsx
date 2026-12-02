import type { ReactNode } from "react"
import { useLocation } from "react-router-dom"

import { useUnreadNotificationCount } from "@/features/notifications"
import { useOrganizationProfile } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import { logout } from "@/shared/auth/keycloak"
import { AppShell, type ShellCrumb } from "@/shared/layout"
import { Button } from "@/shared/ui/button"
import { buildAppNavItems } from "./app-nav"

interface AppPageShellProps {
  title?: ReactNode
  crumbs?: ShellCrumb[]
  aside?: ReactNode
  children: ReactNode
}

function AppPageShell({
  title,
  crumbs = [],
  aside,
  children,
}: AppPageShellProps) {
  const profile = useOrganizationProfile()
  const unreadNotifications = useUnreadNotificationCount()
  const roles = useAuthStore((state) => state.roles)
  const { pathname } = useLocation()
  const items = buildAppNavItems(roles, pathname, unreadNotifications.data ?? 0)

  return (
    <AppShell
      items={items}
      organizationName={profile.data?.organizationName ?? undefined}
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
      title={title}
      crumbs={crumbs}
      aside={aside}
    >
      {children}
    </AppShell>
  )
}

export { AppPageShell }
export type { AppPageShellProps }
