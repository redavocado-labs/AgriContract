import { useQuery } from "@tanstack/react-query"
import { Link, useParams } from "react-router-dom"
import { z } from "zod"

import { capabilities } from "@/features/contracts"
import {
  useCanSaveListings,
  useSavedListingIds,
  useToggleSaveListing,
} from "@/features/listings"
import { getPublicListing } from "@/features/listings/api/listings"
import { ListingDetailView } from "@/features/listings/components/listing-detail-view"
import { parseApiError } from "@/shared/api/errors"
import { PublicShell } from "@/shared/layout"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton, SkeletonPanel } from "@/shared/ui/skeleton"
import { PublicHeader } from "./layouts/public-header"

export function ListingDetailPage() {
  const { id = "" } = useParams()
  const validId = z.guid().safeParse(id).success
  const canSave = useCanSaveListings()
  const { savedIds } = useSavedListingIds()
  const toggleSave = useToggleSaveListing()
  const query = useQuery({
    queryKey: ["public-listing", id],
    queryFn: ({ signal }) => getPublicListing(id, signal),
    enabled: validId,
    retry: false,
  })
  const failure = query.isError ? parseApiError(query.error) : undefined
  const missing =
    !validId ||
    (failure?.status === 404 && failure.code === "LISTING_NOT_FOUND")

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Chi tiết nguồn hàng — AgriContract</title>

      {missing ? (
        <section className="space-y-4">
          <h1 className="text-h1 font-bold text-text-primary">
            Không tìm thấy nguồn hàng
          </h1>
          <p className="text-body text-text-secondary">
            Kiểm tra đường dẫn hoặc chọn một nguồn hàng khác trên sàn.
          </p>
          <Link
            to="/listings"
            className="text-meta font-semibold text-primary hover:underline"
          >
            Về sàn nguồn hàng
          </Link>
        </section>
      ) : null}

      {!missing && query.isPending ? (
        <div role="status" aria-label="Đang tải nguồn hàng" className="space-y-4">
          <Skeleton className="h-12 w-2/3" />
          <SkeletonPanel className="h-64" />
        </div>
      ) : null}

      {!missing && query.isError ? (
        <ErrorState
          error={query.error}
          entityName="nguồn hàng"
          title="Chưa tải được nguồn hàng"
          backHref="/listings"
          backLabel="Về sàn nguồn hàng"
          onRetry={() => void query.refetch()}
        />
      ) : null}

      {query.isSuccess ? (
        <ListingDetailView
          listing={query.data}
          createEnabled={capabilities.create.enabled}
          saved={canSave && savedIds.has(query.data.listingId)}
          onToggleSave={
            canSave
              ? () =>
                  toggleSave.mutate({
                    listingId: query.data.listingId,
                    currentlySaved: savedIds.has(query.data.listingId),
                  })
              : undefined
          }
        />
      ) : null}
    </PublicShell>
  )
}
