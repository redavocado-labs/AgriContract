import { useState } from "react"
import { useNavigate } from "react-router-dom"

import { listingStatusLabel } from "@/features/listings/presentation"
import type { SellerListing } from "@/features/seller-catalog/api/catalog"
import { ProductImagesDialog } from "@/features/seller-catalog/components/product-images-dialog"
import { SellerListingRow } from "@/features/seller-catalog/components/seller-listing-row"
import {
  SellerListingStateDialog,
  type SellerListingStateAction,
} from "@/features/seller-catalog/components/seller-listing-state-dialog"
import { useSellerListings } from "@/features/seller-catalog/hooks/use-seller-catalog"
import { availableSellerListingActions } from "@/features/seller-catalog/lib/available-actions"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonCard } from "@/shared/ui/skeleton"

export function SellerListingsPage() {
  const navigate = useNavigate()
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState("")
  const [statusFilter, setStatusFilter] = useState("ALL")
  const [filterOpen, setFilterOpen] = useState(false)
  const [imagesOpen, setImagesOpen] = useState(false)
  const [stateTarget, setStateTarget] = useState<{
    listing: SellerListing
    action: SellerListingStateAction
  } | null>(null)

  const query = useSellerListings(page)
  const items = query.data?.content ?? []
  const editableItems = items.filter(
    (item) => availableSellerListingActions(item).canEdit
  )

  const normalizedSearch = search.trim().toLowerCase()
  const visibleItems = items.filter((item) => {
    if (statusFilter !== "ALL" && item.status !== statusFilter) return false
    if (!normalizedSearch) return true
    return (item.productName ?? "").toLowerCase().includes(normalizedSearch)
  })

  const chips: FilterChip[] =
    statusFilter !== "ALL"
      ? [
          {
            key: "status",
            label: `Trạng thái: ${listingStatusLabel(statusFilter)}`,
            removable: true,
          },
        ]
      : []

  return (
    <AppPageShell>
      <title>Tin bán của tôi — AgriContract</title>

      <PageHeader
        title="Tin bán của tôi"
        subtitle="Theo dõi khối lượng mở bán, đơn giá chào bán và trạng thái các tin bán cà phê."
        action={
          <div className="flex flex-wrap gap-2 [&>button]:grow sm:[&>button]:grow-0">
            {editableItems.length > 0 ? (
              <Button variant="outline" onClick={() => setImagesOpen(true)}>
                <span>Cập nhật ảnh</span>
              </Button>
            ) : null}
            <Button onClick={() => navigate("/seller/listings/new")}>
              <span>Tạo tin bán mới</span>
            </Button>
          </div>
        }
      />

      {items.length > 0 ? (
        <FilterBar
          searchPlaceholder="Tìm theo tên sản phẩm..."
          searchValue={search}
          onSearchChange={setSearch}
          activeFilterCount={statusFilter !== "ALL" ? 1 : 0}
          onFilterClick={() => setFilterOpen(true)}
          chips={chips}
          onChipRemove={(key) => {
            if (key === "status") setStatusFilter("ALL")
          }}
          resultsSummary={`Hiển thị ${visibleItems.length} / ${items.length} tin bán`}
        />
      ) : null}

      <BottomSheet
        open={filterOpen}
        onOpenChange={setFilterOpen}
        title="Lọc tin bán"
      >
        <div className="space-y-4">
          <SelectDropdown
            id="seller-listing-status"
            label="Trạng thái tin bán"
            value={statusFilter}
            options={[
              { value: "ALL", label: "Tất cả trạng thái" },
              { value: "AVAILABLE", label: listingStatusLabel("AVAILABLE") },
              {
                value: "PARTIALLY_COMMITTED",
                label: listingStatusLabel("PARTIALLY_COMMITTED"),
              },
              { value: "PAUSED", label: listingStatusLabel("PAUSED") },
              { value: "CLOSED", label: listingStatusLabel("CLOSED") },
            ]}
            onChange={(value) => setStatusFilter(value ?? "ALL")}
          />
          <div className="flex justify-end gap-2 pt-2">
            {statusFilter !== "ALL" ? (
              <Button variant="outline" onClick={() => setStatusFilter("ALL")}>
                <span>Xoá lọc</span>
              </Button>
            ) : null}
            <Button onClick={() => setFilterOpen(false)}>
              <span>Áp dụng</span>
            </Button>
          </div>
        </div>
      </BottomSheet>

      {query.isPending ? (
        <div className="space-y-3" role="status" aria-label="Đang tải tin bán">
          <SkeletonCard className="h-24" />
          <SkeletonCard className="h-24" />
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
      ) : visibleItems.length === 0 ? (
        <EmptyState
          icon="search_off"
          title="Không tìm thấy tin bán phù hợp"
          description="Thử từ khoá khác hoặc xoá bộ lọc trạng thái."
          actionLabel="Xoá lọc"
          onAction={() => {
            setSearch("")
            setStatusFilter("ALL")
          }}
        />
      ) : (
        <section className="divide-y divide-border-soft overflow-hidden rounded-lg border border-border bg-surface">
          {visibleItems.map((item) => (
            <SellerListingRow
              key={item.listingId}
              listing={item}
              onSelectAction={(listing, action) =>
                setStateTarget({ listing, action })
              }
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
        listings={editableItems}
      />

      <SellerListingStateDialog
        listing={stateTarget?.listing ?? null}
        action={stateTarget?.action ?? null}
        onClose={() => setStateTarget(null)}
      />
    </AppPageShell>
  )
}
