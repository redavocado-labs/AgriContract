import { Link } from "react-router-dom"

import { AccountMenu } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import { SiteHeader } from "@/shared/layout"
import { buttonVariants } from "@/shared/ui/button"

function workspaceHref(roles: string[]) {
  if (roles.includes("OPERATOR")) return "/operations"
  if (roles.includes("ARBITRATOR")) return "/disputes"
  if (roles.includes("INSPECTOR")) return "/inspections"
  if (roles.includes("ADMIN")) return "/admin/audit"
  return "/workspace"
}

function PublicHeader() {
  const { authenticated, roles } = useAuthStore()

  return (
    <SiteHeader
      accountSlot={
        <div className="flex flex-wrap items-center gap-3">
          {authenticated ? (
            <Link
              to={workspaceHref(roles)}
              className={buttonVariants({ size: "sm" })}
            >
              <span className="ms text-base">dashboard</span>
              <span>Không gian làm việc</span>
            </Link>
          ) : null}
          <AccountMenu />
        </div>
      }
    />
  )
}

export { PublicHeader }
