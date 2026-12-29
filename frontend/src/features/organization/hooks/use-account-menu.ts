import { useState } from "react"

import { useUnreadNotificationCount } from "@/features/notifications"
import { useAuthStore } from "@/shared/auth/auth-store"
import { logout } from "@/shared/auth/keycloak"
import { roleHomeHref } from "@/shared/auth/role-home"
import type { SiteHeaderMenuItem } from "@/shared/layout"
import { useOrganizationProfile } from "./use-organization-profile"

/** Account items shared by the desktop avatar menu and the phone "Menu". */
export function useAccountMenu() {
  const { authenticated, email, roles } = useAuthStore()
  const profile = useOrganizationProfile()
  const unreadQuery = useUnreadNotificationCount()
  const [logoutFailed, setLogoutFailed] = useState(false)

  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const unreadCount = authenticated ? (unreadQuery.data ?? 0) : 0

  const items: SiteHeaderMenuItem[] = [
    {
      key: "workspace",
      label: "Không gian làm việc",
      icon: "dashboard",
      to: roleHomeHref(roles),
    },
    ...(isParty
      ? [
          {
            key: "contracts",
            label: "Hợp đồng của tôi",
            icon: "description",
            to: "/contracts",
          },
        ]
      : []),
    {
      key: "notifications",
      label: "Thông báo",
      icon: "notifications",
      badge: unreadCount > 0 ? unreadCount : undefined,
      to: "/notifications",
    },
    {
      key: "account",
      label: isParty ? "Hồ sơ doanh nghiệp" : "Tài khoản & bảo mật",
      icon: isParty ? "domain" : "person",
      to: "/account",
    },
    {
      key: "logout",
      label: "Đăng xuất",
      icon: "logout",
      danger: true,
      onSelect: () => {
        setLogoutFailed(false)
        void logout().catch(() => setLogoutFailed(true))
      },
    },
  ]

  return {
    authenticated,
    displayName: profile.data?.organizationName || email || "Tài khoản",
    unreadCount,
    items,
    error: logoutFailed ? "Chưa đăng xuất được." : undefined,
  }
}

export type AccountMenuState = ReturnType<typeof useAccountMenu>
