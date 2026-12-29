import { logout } from "@/shared/auth/keycloak"
import { Button } from "@/shared/ui/button"

export function AppLogoutButton() {
  return (
    <Button
      type="button"
      variant="outline"
      className="w-full gap-2 px-3"
      onClick={() => void logout()}
    >
      <span className="ms text-lg" aria-hidden="true">
        logout
      </span>
      <span>Đăng xuất</span>
    </Button>
  )
}
