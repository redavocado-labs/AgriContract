import { useState } from "react"

import { ListingCard } from "@/features/listings"
import {
  useSavedListingsPage,
  useToggleSaveListing,
} from "@/features/listings/hooks/use-saved-listings"
import {
  listingPriceUnit,
  listingStatusLabel,
  listingStatusVariant,
} from "@/features/listings/presentation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SkeletonCard } from "@/shared/ui/skeleton"

export function SavedListingsPage() {
  const [page, setPage] = useState(0)
  const query = useSavedListingsPage(page)
  const toggleSave = useToggleSaveListing()

  const items = query.data?.content ?? []

  return (
    <AppPageShell>
      <title>Tin đã lưu — AgriContract</title>

      <PageHeader
        title="Tin đã lưu"
        subtitle="Các nguồn hàng bạn đã đánh dấu để tiện so sánh và gửi đề nghị hợp đồng."
      />

      {query.isPending ? (
        <div
          role="status"
          aria-label="Đang tải danh sách tin đã lưu"
          className="space-y-4"
        >
          <SkeletonCard className="h-36" />
          <SkeletonCard className="h-36" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được tin đã lưu"
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          title="Chưa có tin bán nào được lưu"
          description="Nhấn biểu tượng lưu trên các nguồn hàng phù hợp để theo dõi tại đây."
          actionLabel="Khám phá sàn nguồn hàng"
          actionHref="/listings"
        />
      ) : (
        <div className="space-y-4">
          {items.map((listing) => {
            const rep = listing.sellerReputation
            return (
              <ListingCard
                key={listing.listingId}
                id={listing.listingId}
                title={listing.productName ?? "Nguồn hàng"}
                region={listing.regionText}
                quantityAvailableKg={listing.quantityAvailable ?? 0}
                minOrderKg={listing.minOrderQuantity}
                unitPriceVnd={listing.askingUnitPrice}
                unitLabel={listingPriceUnit(listing.unitOfMeasure)}
                statusLabel={listingStatusLabel(listing.status)}
                statusVariant={listingStatusVariant(listing.status)}
                reputationScore={rep?.score ?? null}
                reputationLocked={Boolean(rep?.locked)}
                reputationUnknown={Boolean(rep && rep.score === null)}
                sellerReputationHref={`/reputation/${encodeURIComponent(listing.sellerId)}`}
                saved
                onToggleSave={() =>
                  toggleSave.mutate({
                    listingId: listing.listingId,
                    currentlySaved: true,
                  })
                }
              />
            )
          })}

          {query.data.totalPages > 1 ? (
            <Pagination
              page={page + 1}
              totalPages={query.data.totalPages}
              onPageChange={(next) => setPage(next - 1)}
            />
          ) : null}
        </div>
      )}
    </AppPageShell>
  )
}
