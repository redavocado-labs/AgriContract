import type { ReactNode } from "react"
import { useLocation } from "react-router-dom"

import { AccountMenu, useOrganizationProfile } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import { AppShell, type ShellCrumb } from "@/shared/layout"
import { buildAppNavItems, isConsoleRoute } from "./app-nav"

interface AppPageShellProps {
  title?: ReactNode
  crumbs?: ShellCrumb[]
  aside?: ReactNode
  children: ReactNode
}

function AppPageShell({
  title,
  crumbs = [{ label: "Hợp đồng", to: "/contracts" }],
  aside,
  children,
}: AppPageShellProps) {
  const profile = useOrganizationProfile()
  const roles = useAuthStore((state) => state.roles)
  const { pathname } = useLocation()
  const items = buildAppNavItems(roles, pathname)

  return (
    <AppShell
      items={items}
      organizationName={profile.data?.organizationName ?? undefined}
      accountSlot={<AccountMenu />}
      title={title}
      crumbs={crumbs}
      aside={aside}
      consoleTheme={isConsoleRoute(pathname)}
    >
      {children}
    </AppShell>
  )
}

export { AppPageShell }
export type { AppPageShellProps }
