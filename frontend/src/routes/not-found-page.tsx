import { useAuthStore } from "@/shared/auth/auth-store"
import { roleHomeHref } from "@/shared/auth/role-home"
import { PublicShell } from "@/shared/layout"
import { ErrorState } from "@/shared/ui/error-state"
import { AppPageShell } from "./layouts/app-page-shell"
import { PublicHeader } from "./layouts/public-header"

export function NotFoundPage() {
  const status = useAuthStore((state) => state.status)
  const authenticated = useAuthStore((state) => state.authenticated)
  const roles = useAuthStore((state) => state.roles)

  if (status === "initializing") {
    return (
      <p role="status" className="px-6 py-12 text-text-secondary">
        Đang kiểm tra phiên đăng nhập…
      </p>
    )
  }

  const content = (
    <ErrorState
      kind="not_found"
      notFoundTitle="Không tìm thấy trang"
      notFoundDescription="Đường dẫn bạn mở không tồn tại hoặc đã thay đổi."
      backHref={authenticated ? roleHomeHref(roles) : "/"}
      backLabel={authenticated ? "Về trang của bạn" : "Về trang chủ"}
    />
  )

  if (authenticated) {
    return (
      <AppPageShell>
        <title>Không tìm thấy trang — AgriContract</title>
        {content}
      </AppPageShell>
    )
  }

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Không tìm thấy trang — AgriContract</title>
      {content}
    </PublicShell>
  )
}
