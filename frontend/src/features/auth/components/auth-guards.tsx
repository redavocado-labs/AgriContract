import { useEffect, useState, type ReactNode } from "react"
import { Outlet, useLocation } from "react-router-dom"
import { useAuthStore, type AppRole } from "@/shared/auth/auth-store"
import { login, logout } from "@/shared/auth/keycloak"
import { roleHomeHref } from "@/shared/auth/role-home"
import { AppShell, buildAppNavItems } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"

const ROLE_AUDIENCE_LABEL: Record<AppRole, string> = {
  BUYER: "Bên mua",
  SELLER: "Bên bán",
  INSPECTOR: "Giám định",
  OPERATOR: "Ban vận hành",
  ARBITRATOR: "Trọng tài",
  ADMIN: "Quản trị",
}

function roleAudienceDescription(roles: readonly AppRole[]): string {
  const labels = roles.map((role) => ROLE_AUDIENCE_LABEL[role])
  if (labels.length === 0) {
    return "Tài khoản hiện tại không thuộc phạm vi truy cập trang này."
  }
  if (labels.length === 1) {
    return `Trang này dành cho ${labels[0]}.`
  }
  return `Trang này dành cho ${labels.slice(0, -1).join(", ")} hoặc ${labels[labels.length - 1]}.`
}

export function RequireAuth({ children }: { children?: ReactNode }) {
  const { authenticated, status, error } = useAuthStore()
  const [redirectError, setRedirectError] = useState(false)
  useEffect(() => {
    if (status === "ready" && !authenticated) {
      void login({ redirectUri: window.location.href }).catch(() =>
        setRedirectError(true)
      )
    }
  }, [status, authenticated])
  if (status === "error" || redirectError)
    return (
      <div className="p-6">
        <Banner variant="danger">
          {error || "Không thể mở trang đăng nhập."}
        </Banner>
        <Button onClick={() => window.location.reload()}>Thử lại</Button>
      </div>
    )
  if (status !== "ready" || !authenticated)
    return (
      <p role="status" className="p-6">
        Đang kiểm tra phiên đăng nhập…
      </p>
    )
  return children ?? <Outlet />
}

export function RequireRole({
  roles,
  children,
}: {
  roles: readonly AppRole[]
  children?: ReactNode
}) {
  const granted = useAuthStore((state) => state.roles)
  const { pathname } = useLocation()
  return (
    <RequireAuth>
      {granted.some((role) => roles.includes(role)) ? (
        children ?? <Outlet />
      ) : (
        <AppShell
          items={buildAppNavItems(granted, pathname)}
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
        >
          <ErrorState
            kind="forbidden"
            forbiddenTitle="Bạn không xem được trang này"
            forbiddenDescription={roleAudienceDescription(roles)}
            backHref={roleHomeHref(granted)}
            backLabel="Về trang của bạn"
          />
        </AppShell>
      )}
    </RequireAuth>
  )
}
