import { useMyOrganization } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import type { Listing } from "../api/listings"

/**
 * Tells whether a listing belongs to the viewer's organization (D132). Only a
 * seller can own one, so nobody else asks for their organization here. False
 * while it is unknown: loading, failed, or a seller without an organization.
 */
export function useIsOwnListing() {
  const isSeller = useAuthStore(
    (state) => state.authenticated && state.roles.includes("SELLER")
  )
  const { data } = useMyOrganization(isSeller)
  const organizationId = isSeller ? data?.organizationId : undefined
  return (listing: Pick<Listing, "sellerOrganizationId">) =>
    organizationId !== undefined &&
    listing.sellerOrganizationId === organizationId
}
