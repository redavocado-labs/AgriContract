import { Link, useNavigate } from "react-router-dom"

import { Avatar } from "@/shared/ui/avatar"
import { DropdownMenu } from "@/shared/ui/dropdown-menu"
import type { AccountMenuState } from "../hooks/use-account-menu"

/** Account area of the wide `SiteHeader`; narrow headers list the same items in "Menu". */
export function AccountMenu({ account }: { account: AccountMenuState }) {
  const navigate = useNavigate()
  const { authenticated, displayName, unreadCount, items, error } = account

  if (!authenticated)
    return (
      <div className="flex items-center gap-4 text-sm">
        <Link to="/login">Đăng nhập</Link>
        <Link to="/register" className="text-primary">
          Đăng ký
        </Link>
      </div>
    )

  return (
    <div className="flex items-center gap-2">
      <DropdownMenu
        triggerLabel={`Menu tài khoản ${displayName}`}
        unreadBadge={unreadCount > 0 ? unreadCount : undefined}
        triggerText={
          <span className="inline-flex items-center gap-2">
            <Avatar name={displayName} size={24} />
            <span className="max-w-44 truncate">{displayName}</span>
            {unreadCount > 0 ? (
              <span className="sr-only">{` (${unreadCount} thông báo chưa đọc)`}</span>
            ) : null}
          </span>
        }
        items={items.map(({ to, onSelect, ...item }) => ({
          ...item,
          onSelect: to ? () => navigate(to) : onSelect,
        }))}
      />
      {error ? (
        <span role="alert" className="text-caption text-danger">
          {error}
        </span>
      ) : null}
    </div>
  )
}
