import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { canReserveListing, searchListings } from "@/features/listings"
import { useAuthStore } from "@/shared/auth/auth-store"
import { EmptyState } from "@/shared/ui/empty-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { contractError } from "../types/presentation"

export function formatOfferKg(value: number | null | undefined) {
  return value == null
    ? "Chưa có thông tin"
    : `${value.toLocaleString("vi-VN")} kg`
}

export function ListingPicker({ onPick }: { onPick: (id: string) => void }) {
  const [page, setPage] = useState(0)
  const viewerId = useAuthStore((state) => state.userId)
  const query = useQuery({
    queryKey: ["listings", viewerId, page],
    queryFn: ({ signal }) => searchListings(page, signal),
    enabled: !!viewerId,
    retry: false,
  })
  if (query.isPending)
    return (
      <div
        role="status"
        aria-label="Đang tải nguồn hàng"
        className="grid gap-3 md:grid-cols-2"
      >
        <SkeletonCard className="h-32" />
        <SkeletonCard className="h-32" />
      </div>
    )
  if (query.isError)
    return (
      <EmptyState
        variant="error"
        title="Chưa tải được nguồn hàng"
        description={contractError(query.error)}
        actionLabel="Thử lại"
        onAction={() => void query.refetch()}
      />
    )
  const listings = query.data.content.filter(
    (item) => item.sellerId !== viewerId && canReserveListing(item)
  )
  return (
    <section className="space-y-4">
      <p className="text-sm text-text-secondary">
        Chọn một nguồn hàng cà phê đang mở bán. Số lượng khả dụng và đơn giá lấy
        tại thời điểm chọn.
      </p>
      {listings.length === 0 ? (
        <EmptyState
          title="Chưa có nguồn hàng đang mở bán"
          description="Khi bên bán đăng nguồn hàng cà phê đã được duyệt, nguồn hàng sẽ hiện ở đây."
        />
      ) : (
        <div className="grid gap-3 md:grid-cols-2">
          {listings.map((item) => (
            <RecordCard
              key={item.listingId}
              code={item.productName ?? "Cà phê"}
              subtitle={item.regionText ?? item.warehouseLocation ?? undefined}
              highlight={
                <MoneyDisplay amount={item.askingUnitPrice} unit="₫/kg" />
              }
              rows={[
                { label: "Khả dụng", value: formatOfferKg(item.quantityAvailable) },
                {
                  label: "Đặt tối thiểu",
                  value: formatOfferKg(item.minOrderQuantity),
                },
              ]}
              chevron
              onClick={() => onPick(item.listingId)}
            />
          ))}
        </div>
      )}
      {query.data.totalPages > 1 && (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(p) => setPage(p - 1)}
        />
      )}
    </section>
  )
}
