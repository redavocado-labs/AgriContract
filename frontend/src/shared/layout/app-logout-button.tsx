import { logout } from "@/shared/auth/keycloak"
import { Button } from "@/shared/ui/button"

export function AppLogoutButton() {
  return (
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
  )
}
