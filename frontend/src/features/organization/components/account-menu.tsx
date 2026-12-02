import { useState } from "react"
import { Link, useNavigate } from "react-router-dom"

import { useUnreadNotificationCount } from "@/features/notifications"
import { useAuthStore } from "@/shared/auth/auth-store"
import { logout } from "@/shared/auth/keycloak"
import { roleHomeHref } from "@/shared/auth/role-home"
import { Avatar } from "@/shared/ui/avatar"
import { DropdownMenu, type DropdownMenuItem } from "@/shared/ui/dropdown-menu"
import { useOrganizationProfile } from "../hooks/use-organization-profile"

export function AccountMenu() {
  const { authenticated, email, roles } = useAuthStore()
  const profile = useOrganizationProfile()
  const unreadQuery = useUnreadNotificationCount()
  const navigate = useNavigate()
  const [error, setError] = useState(false)

  if (!authenticated)
    return (
      <div className="flex items-center gap-4 text-sm">
        <Link to="/login">Đăng nhập</Link>
        <Link to="/register" className="text-primary">
          Đăng ký
        </Link>
      </div>
    )

  const displayName = profile.data?.organizationName || email || "Tài khoản"
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const unreadCount = unreadQuery.data ?? 0

  const items: DropdownMenuItem[] = [
    {
      key: "workspace",
      label: "Không gian làm việc",
      icon: "dashboard",
      onSelect: () => navigate(roleHomeHref(roles)),
    },
    ...(isParty
      ? [
          {
            key: "contracts",
            label: "Hợp đồng của tôi",
            icon: "description",
            onSelect: () => navigate("/contracts"),
          },
        ]
      : []),
    {
      key: "notifications",
      label: "Thông báo",
      icon: "notifications",
      badge: unreadCount > 0 ? unreadCount : undefined,
      onSelect: () => navigate("/notifications"),
    },
    {
      key: "account",
      label: isParty ? "Hồ sơ doanh nghiệp" : "Tài khoản & bảo mật",
      icon: isParty ? "domain" : "manage_accounts",
      onSelect: () => navigate("/account"),
    },
    {
      key: "logout",
      label: "Đăng xuất",
      icon: "logout",
      danger: true,
      onSelect: () => void logout().catch(() => setError(true)),
    },
  ]

  return (
    <div className="flex items-center gap-2">
      <DropdownMenu
        triggerLabel={
          unreadCount > 0
            ? `Menu tài khoản ${displayName} (${unreadCount} thông báo chưa đọc)`
            : `Menu tài khoản ${displayName}`
        }
        unreadBadge={unreadCount > 0 ? unreadCount : undefined}
        triggerText={
          <span className="inline-flex items-center gap-2">
            <Avatar name={displayName} size={24} />
            <span className="hidden max-w-44 truncate md:inline">
              {displayName}
            </span>
            <span className="sr-only md:hidden">{`Menu tài khoản ${displayName}`}</span>
            {unreadCount > 0 ? (
              <span className="sr-only">{` (${unreadCount} thông báo chưa đọc)`}</span>
            ) : null}
          </span>
        }
        items={items}
      />
      {error && (
        <span role="alert" className="text-caption text-danger">
          Chưa đăng xuất được.
        </span>
      )}
    </div>
  )
}
