import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link, useSearchParams } from "react-router-dom"

import { ListingCard } from "@/features/listings"
import { searchMarketplace } from "@/features/listings/api/listings"
import {
  listingPriceUnit,
  listingStatusLabel,
  listingStatusVariant,
} from "@/features/listings/presentation"
import { useAuthStore } from "@/shared/auth/auth-store"
import { PublicShell } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { PublicHeader } from "./layouts/public-header"

const SCORE_OPTIONS = ["80", "85", "90"]

export function MarketplacePage() {
  const viewerId = useAuthStore((state) =>
    state.authenticated ? state.userId : undefined
  )
  const [params, setParams] = useSearchParams()
  const [search, setSearch] = useState("")
  const [filterOpen, setFilterOpen] = useState(false)
  const requestedPage = Number(params.get("page") ?? "1")
  const page =
    Number.isInteger(requestedPage) &&
    requestedPage >= 1 &&
    requestedPage <= 10_001
      ? requestedPage
      : 1
  const requestedScore = params.get("minSellerScore") ?? ""
  const score =
    viewerId && SCORE_OPTIONS.includes(requestedScore) ? requestedScore : ""

  const query = useQuery({
    queryKey: ["marketplace", viewerId, page, score],
    queryFn: ({ signal }) =>
      searchMarketplace(
        page - 1,
        viewerId,
        score === "" ? undefined : Number(score),
        signal
      ),
    retry: false,
  })

  function setFilter(nextPage: number, nextScore: string) {
    const next = new URLSearchParams()
    if (nextPage > 1) next.set("page", String(nextPage))
    if (nextScore) next.set("minSellerScore", nextScore)
    setParams(next)
  }

  const normalizedSearch = search.trim().toLowerCase()
  const visibleListings = (query.data?.content ?? []).filter((item) => {
    if (!normalizedSearch) return true
    return (
      (item.productName ?? "").toLowerCase().includes(normalizedSearch) ||
      (item.regionText ?? "").toLowerCase().includes(normalizedSearch)
    )
  })

  const chips: FilterChip[] = score
    ? [{ key: "score", label: `Điểm uy tín ≥ ${score}`, removable: true }]
    : []

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Sàn nguồn hàng — AgriContract</title>

      <PageHeader
        title="Sàn nguồn hàng"
        subtitle="Tìm nguồn cà phê mở bán theo hợp đồng có ký quỹ bảo chứng."
      />

      {!viewerId ? (
        <Banner>
          <span>
            <Link className="font-semibold underline" to="/login">
              Đăng nhập
            </Link>{" "}
            để xem uy tín bên bán và gửi đề nghị hợp đồng.
          </span>
        </Banner>
      ) : null}

      <FilterBar
        searchPlaceholder="Tìm theo tên nguồn hàng hoặc vùng trồng..."
        searchValue={search}
        onSearchChange={setSearch}
        activeFilterCount={score ? 1 : 0}
        onFilterClick={viewerId ? () => setFilterOpen(true) : undefined}
        chips={chips}
        onChipRemove={(key) => {
          if (key === "score") setFilter(1, "")
        }}
        resultsSummary={
          query.data
            ? `Hiển thị ${visibleListings.length} / ${query.data.content.length} nguồn hàng trên trang này`
            : undefined
        }
      />

      {viewerId ? (
        <BottomSheet
          open={filterOpen}
          onOpenChange={setFilterOpen}
          title="Lọc nguồn hàng"
          description="Bộ lọc áp dụng trên từng trang. Nguồn hàng chưa có điểm uy tín vẫn xuất hiện."
        >
          <div className="space-y-4">
            <SelectDropdown
              id="marketplace-score"
              label="Điểm uy tín tối thiểu"
              value={score || "ALL"}
              options={[
                { value: "ALL", label: "Tất cả" },
                ...SCORE_OPTIONS.map((value) => ({
                  value,
                  label: `Từ ${value} điểm trở lên`,
                })),
              ]}
              onChange={(value) => setFilter(1, value === "ALL" ? "" : (value ?? ""))}
            />
            <div className="flex justify-end gap-2 pt-2">
              {score ? (
                <Button variant="outline" onClick={() => setFilter(1, "")}>
                  <span>Xoá lọc</span>
                </Button>
              ) : null}
              <Button onClick={() => setFilterOpen(false)}>
                <span>Áp dụng</span>
              </Button>
            </div>
          </div>
        </BottomSheet>
      ) : null}

      {query.isPending ? (
        <div role="status" aria-label="Đang tải nguồn hàng" className="space-y-4">
          <Skeleton className="h-36" />
          <Skeleton className="h-36" />
        </div>
      ) : null}

      {query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được nguồn hàng"
          description="Vui lòng thử lại để cập nhật danh sách."
          onRetry={() => void query.refetch()}
        />
      ) : null}

      {query.isSuccess ? (
        <div className="space-y-4">
          {query.data.reputationStatus === "UNAVAILABLE" ? (
            <Banner role="status" variant="warning">
              Chưa đọc được điểm uy tín của một số bên bán. Các nguồn hàng đó vẫn xuất hiện.
            </Banner>
          ) : null}
          {query.data.reputationStatus === "SIGN_IN_REQUIRED" && viewerId ? (
            <Banner role="status" variant="warning">
              Phiên này chưa xem được điểm uy tín của bên bán.
            </Banner>
          ) : null}

          {visibleListings.length > 0 ? (
            <div className="space-y-4">
              {visibleListings.map((listing) => {
                const rep = viewerId ? listing.sellerReputation : null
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
                    isOwnOrganization={Boolean(viewerId && listing.sellerId === viewerId)}
                    sellerReputationHref={`/reputation/${encodeURIComponent(listing.sellerId)}`}
                  />
                )
              })}
            </div>
          ) : (
            <EmptyState
              title={
                score
                  ? "Không có tin phù hợp với bộ lọc."
                  : "Chưa có nguồn hàng trên trang này"
              }
              description={
                score
                  ? "Thử trang khác hoặc chọn mức điểm thấp hơn."
                  : "Khi có nguồn hàng mở bán, thông tin sẽ xuất hiện tại đây."
              }
              {...(score
                ? {
                    actionLabel: "Xoá lọc",
                    onAction: () => setFilter(1, ""),
                  }
                : page > 1
                  ? {
                      actionLabel: "Về trang đầu",
                      onAction: () => setFilter(1, score),
                    }
                  : {})}
            />
          )}

          {query.data.totalPages > 1 && page <= query.data.totalPages ? (
            <Pagination
              page={page}
              totalPages={query.data.totalPages}
              onPageChange={(next) => setFilter(next, score)}
            />
          ) : null}
        </div>
      ) : null}
    </PublicShell>
  )
}
