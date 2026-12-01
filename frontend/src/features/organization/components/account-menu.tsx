import { useState } from "react"
import { Link, useNavigate } from "react-router-dom"

import { useAuthStore } from "@/shared/auth/auth-store"
import { logout } from "@/shared/auth/keycloak"
import { Avatar } from "@/shared/ui/avatar"
import { DropdownMenu, type DropdownMenuItem } from "@/shared/ui/dropdown-menu"
import { useOrganizationProfile } from "../hooks/use-organization-profile"

function workspaceHref(roles: string[]) {
  if (roles.includes("OPERATOR")) return "/operations"
  if (roles.includes("ARBITRATOR")) return "/disputes"
  if (roles.includes("INSPECTOR")) return "/inspections"
  if (roles.includes("ADMIN")) return "/admin/audit"
  return "/workspace"
}

export function AccountMenu() {
  const { authenticated, email, roles } = useAuthStore()
  const profile = useOrganizationProfile()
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

  const items: DropdownMenuItem[] = [
    {
      key: "workspace",
      label: "Không gian làm việc",
      icon: "dashboard",
      onSelect: () => navigate(workspaceHref(roles)),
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
      key: "account",
      label: "Hồ sơ doanh nghiệp",
      icon: "domain",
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
        triggerLabel={`Menu tài khoản ${displayName}`}
        triggerText={
          <span className="inline-flex items-center gap-2">
            <Avatar name={displayName} size={24} />
            <span className="truncate">{displayName}</span>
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
