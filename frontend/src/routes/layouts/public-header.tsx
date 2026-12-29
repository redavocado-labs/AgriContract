import { Link } from "react-router-dom"

import { AccountMenu, useAccountMenu } from "@/features/organization"
import { SiteHeader } from "@/shared/layout"

function PublicHeader() {
  const account = useAccountMenu()

  return (
    <SiteHeader
      accountSlot={<AccountMenu account={account} />}
      narrowAction={
        account.authenticated ? undefined : (
          <Link
            to="/login"
            className="inline-flex min-h-11 items-center px-1 text-sm"
          >
            Đăng nhập
          </Link>
        )
      }
      unreadCount={account.unreadCount}
      menuSection={
        account.authenticated
          ? {
              title: account.displayName,
              items: account.items,
              error: account.error,
            }
          : {
              items: [
                { key: "login", label: "Đăng nhập", to: "/login" },
                { key: "register", label: "Đăng ký", to: "/register" },
              ],
            }
      }
    />
  )
}

export { PublicHeader }
