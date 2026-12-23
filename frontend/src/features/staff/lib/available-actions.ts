import type { AppRole } from "@/shared/auth/auth-store"
import type { AccountRow } from "../api/staff"

export interface StaffRowActions {
  isSelf: boolean
  canLock: boolean
  canUnlock: boolean
}

export function canCreateStaffAccount(viewerRoles: readonly AppRole[]): boolean {
  return viewerRoles.includes("ADMIN")
}

export function getStaffRowActions(
  row: Pick<AccountRow, "userId">,
  viewerUserId: string | undefined,
  viewerRoles: readonly AppRole[]
): StaffRowActions {
  const isSelf = Boolean(viewerUserId && row.userId === viewerUserId)
  const isAdmin = viewerRoles.includes("ADMIN")
  return {
    isSelf,
    canLock: isAdmin && !isSelf,
    canUnlock: isAdmin && !isSelf,
  }
}

export interface InspectorRowActions {
  canSetLicence: boolean
}

export function getInspectorRowActions(
  row: Pick<AccountRow, "role">,
  viewerRoles: readonly AppRole[]
): InspectorRowActions {
  return {
    canSetLicence: viewerRoles.includes("OPERATOR") && row.role === "INSPECTOR",
  }
}
