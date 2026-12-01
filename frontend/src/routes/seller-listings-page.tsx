import { useState } from "react"
import { useNavigate } from "react-router-dom"

import { listingStatusLabel } from "@/features/listings/presentation"
import { ProductImagesDialog } from "@/features/seller-catalog/components/product-images-dialog"
import { useSellerListings } from "@/features/seller-catalog/hooks/use-seller-catalog"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton } from "@/shared/ui/skeleton"

export function SellerListingsPage() {
  const navigate = useNavigate()
  const [page, setPage] = useState(0)
  const [imagesOpen, setImagesOpen] = useState(false)
  const query = useSellerListings(page)
  const items = query.data?.content ?? []

  return (
    <AppPageShell>
      <title>Tin bán của tôi — AgriContract</title>

      <PageHeader
        title="Tin bán của tôi"
        subtitle="Theo dõi khối lượng mở bán, đơn giá chào bán và trạng thái các tin bán cà phê."
        action={
          <div className="flex flex-wrap gap-2">
            {items.length > 0 ? (
              <Button variant="outline" onClick={() => setImagesOpen(true)}>
                <span>Cập nhật ảnh</span>
              </Button>
            ) : null}
            <Button variant="outline" onClick={() => navigate("/seller/plots")}>
              <span>Quản lý lô đất</span>
            </Button>
          </div>
        }
      />

      {query.isPending ? (
        <div className="space-y-3" role="status" aria-label="Đang tải tin bán">
          <Skeleton className="h-24" />
          <Skeleton className="h-24" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách tin bán"
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="storefront"
          title="Chưa có tin bán nào"
          description="Hãy đảm bảo bạn đã đăng ký ít nhất một lô đất trước khi tạo tin bán mới."
          actionLabel="Mở quản lý lô đất"
          onAction={() => navigate("/seller/plots")}
        />
      ) : (
        <section className="overflow-hidden rounded-lg border border-border bg-surface divide-y divide-border-soft">
          {items.map((item) => (
            <ActionRow
              key={item.listingId}
              lead={<span className="ms text-xl">storefront</span>}
              title={item.productName ?? "Tin bán cà phê"}
              badge={listingStatusLabel(item.status)}
              tone={item.status === "AVAILABLE" ? "success" : "neutral"}
              meta={
                <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span>
                    <MoneyDisplay amount={item.askingUnitPrice} />
                  </span>
                  <span>·</span>
                  <span className="whitespace-nowrap">
                    {`Còn ${new Intl.NumberFormat("vi-VN").format(item.quantityAvailable ?? 0)} kg`}
                  </span>
                </span>
              }
              cta="Xem tin bán"
              to={`/listings/${encodeURIComponent(item.listingId)}`}
            />
          ))}
        </section>
      )}

      {query.data && query.data.totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      ) : null}

      <ProductImagesDialog
        open={imagesOpen}
        onOpenChange={setImagesOpen}
        listings={items}
      />
    </AppPageShell>
  )
}
