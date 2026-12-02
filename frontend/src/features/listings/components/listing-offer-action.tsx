import { Link } from "react-router-dom"

import { useOrganizationPermissions } from "@/features/organization"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import type { Listing } from "../api/listings"
import { canReserveListing } from "../presentation"

export function ListingOfferAction({
  listing,
  createEnabled,
}: {
  listing: Listing
  createEnabled: boolean
}) {
  const { authenticated, roles, userId } = useAuthStore()
  const { canCreateOrSign, profile } = useOrganizationPermissions()

  if (!createEnabled || !canReserveListing(listing)) {
    return (
      <Banner variant="info">
        Nguồn hàng này hiện chưa nhận đề nghị hợp đồng.
      </Banner>
    )
  }
  if (!authenticated) {
    return (
      <div className="flex flex-col gap-2">
        <Link
          to="/login"
          className={buttonVariants({ size: "lg", fullWidth: true })}
        >
          <span>Đăng nhập để gửi đề nghị</span>
        </Link>
        <Link
          to="/register"
          className={buttonVariants({ variant: "outline", fullWidth: true })}
        >
          <span>Đăng ký doanh nghiệp</span>
        </Link>
      </div>
    )
  }
  if (!roles.includes("BUYER") || userId === listing.sellerId) {
    return (
      <Banner variant="info">
        Chỉ bên mua mới có thể gửi đề nghị cho nguồn hàng này.
      </Banner>
    )
  }
  if (profile.isFetching) {
    return <p role="status">Đang kiểm tra hồ sơ doanh nghiệp…</p>
  }
  if (profile.isError) {
    return (
      <Banner
        variant="warning"
        role="alert"
        actionLabel="Thử lại"
        onAction={() => void profile.refetch()}
      >
        Chưa kiểm tra được hồ sơ doanh nghiệp.
      </Banner>
    )
  }
  if (!canCreateOrSign) {
    return (
      <div className="space-y-2">
        <Banner variant="warning">
          Cần hồ sơ doanh nghiệp đã xác minh để gửi đề nghị.
        </Banner>
        <Link
          to="/account"
          className="text-meta font-semibold text-primary hover:underline"
        >
          Xem hồ sơ doanh nghiệp
        </Link>
      </div>
    )
  }
  return (
    <Link
      to={`/contracts/new?listingId=${encodeURIComponent(listing.listingId)}`}
      className={buttonVariants({ size: "lg", fullWidth: true })}
    >
      <span>Gửi đề nghị</span>
    </Link>
  )
}
