import type { AppRole } from "./auth-store"

/** Landing route for a signed-in user, by highest-priority role. */
export function roleHomeHref(roles: readonly AppRole[] | readonly string[]) {
  const list = roles as readonly string[]
  if (list.includes("OPERATOR")) return "/operations"
  if (list.includes("ARBITRATOR")) return "/disputes"
  if (list.includes("INSPECTOR")) return "/inspections"
  if (list.includes("ADMIN")) return "/admin/audit"
  return "/workspace"
}
