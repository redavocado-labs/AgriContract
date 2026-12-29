import type { ReactNode } from "react"
import { useLocation } from "react-router-dom"

import { useUnreadNotificationCount } from "@/features/notifications"
import { useOrganizationProfile } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import { AppLogoutButton, AppShell, type ShellCrumb } from "@/shared/layout"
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
      accountSlot={<AppLogoutButton />}
      unreadCount={unreadNotifications.data ?? 0}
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
