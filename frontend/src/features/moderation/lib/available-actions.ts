import type { CategoryDetail } from "../api/categories"
import type { StaffListingRow } from "../api/listings"

export type CategoryAction =
  | "approve"
  | "reject"
  | "rename"
  | "assignCommodity"
  | "archive"
  | "unarchive"

export function availableCategoryActions(
  category: CategoryDetail
): CategoryAction[] {
  switch (category.status) {
    case "PENDING":
      return ["approve", "reject", "rename"]
    case "APPROVED":
      return category.commodity === null
        ? ["assignCommodity", "rename", "archive"]
        : ["rename", "archive"]
    case "ARCHIVED":
      return ["unarchive"]
    case "REJECTED":
      return []
  }
}

export type StaffListingAction = "suspend" | "unsuspend"

export function availableStaffListingAction(
  listing: StaffListingRow
): StaffListingAction {
  return listing.suspended ? "unsuspend" : "suspend"
}
