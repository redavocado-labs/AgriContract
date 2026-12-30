import { useEffect, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link, useSearchParams } from "react-router-dom"

import {
  ListingCard,
  MarketplaceFilterSheet,
  MarketplaceSearchBar,
  provinceNameByCode,
  useCanSaveListings,
  useIsOwnListing,
  useProvinces,
  useSavedListingIds,
  useToggleSaveListing,
} from "@/features/listings"
import { searchMarketplace } from "@/features/listings/api/listings"
import {
  isShowableProductImage,
  listingPriceUnit,
  listingStatusLabel,
  listingStatusVariant,
} from "@/features/listings/presentation"
import { useAuthStore } from "@/shared/auth/auth-store"
import { PublicShell } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { PublicHeader } from "./layouts/public-header"

const SCORE_OPTIONS = ["80", "85", "90"]

export function MarketplacePage() {
  const viewerId = useAuthStore((state) =>
    state.authenticated ? state.userId : undefined
  )
  const canSave = useCanSaveListings()
  const isOwnListing = useIsOwnListing()
  const { savedIds } = useSavedListingIds()
  const toggleSave = useToggleSaveListing()
  const provincesQuery = useProvinces()

  const [params, setParams] = useSearchParams()
  const urlQ = params.get("q") ?? ""
  const province = params.get("province") ?? ""
  const [searchInput, setSearchInput] = useState(urlQ)
  const [filterOpen, setFilterOpen] = useState(false)

  useEffect(() => {
    setSearchInput(urlQ)
  }, [urlQ])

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

  function setFilter(next: {
    page?: number
    score?: string
    q?: string
    province?: string
  }) {
    const p = next.page ?? page
    const s = next.score !== undefined ? next.score : score
    const q = next.q !== undefined ? next.q : urlQ
    const prov = next.province !== undefined ? next.province : province
    const updated = new URLSearchParams()
    if (p > 1) updated.set("page", String(p))
    if (s) updated.set("minSellerScore", s)
    if (q) updated.set("q", q)
    if (prov) updated.set("province", prov)
    setParams(updated, { replace: true })
  }

  useEffect(() => {
    const trimmed = searchInput.trim().slice(0, 100)
    if (trimmed === urlQ) return
    const timer = setTimeout(() => {
      setFilter({ page: 1, q: trimmed })
    }, 300)
    return () => clearTimeout(timer)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchInput, urlQ])

  const query = useQuery({
    queryKey: ["marketplace", viewerId, page, score, urlQ, province],
    queryFn: ({ signal }) =>
      searchMarketplace(
        page - 1,
        viewerId,
        score === "" ? undefined : Number(score),
        signal,
        { q: urlQ || undefined, province: province || undefined }
      ),
    retry: false,
  })

  const visibleListings = query.data?.content ?? []
  const activeFilterCount = (score ? 1 : 0) + (province ? 1 : 0)

  const chips: { key: "score" | "province"; label: string }[] = [
    ...(score
      ? [{ key: "score" as const, label: `Điểm uy tín ≥ ${score}` }]
      : []),
    ...(province
      ? [
          {
            key: "province" as const,
            label: `Tỉnh: ${provinceNameByCode(provincesQuery.data, province)}`,
          },
        ]
      : []),
  ]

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

      <MarketplaceSearchBar
        searchInput={searchInput}
        onSearchChange={setSearchInput}
        onSelectSuggestion={(item) => {
          setSearchInput(item.text)
          setFilter({ page: 1, q: item.text })
        }}
        activeFilterCount={activeFilterCount}
        onOpenFilter={() => setFilterOpen(true)}
        chips={chips}
        onRemoveChip={(key) => {
          if (key === "score") setFilter({ page: 1, score: "" })
          if (key === "province") setFilter({ page: 1, province: "" })
        }}
        resultsSummary={
          query.data
            ? `Hiển thị ${visibleListings.length} / ${query.data.totalElements} nguồn hàng`
            : undefined
        }
      />

      <MarketplaceFilterSheet
        open={filterOpen}
        onOpenChange={setFilterOpen}
        signedIn={Boolean(viewerId)}
        province={province}
        score={score}
        activeFilterCount={activeFilterCount}
        onProvinceChange={(next) => setFilter({ page: 1, province: next })}
        onScoreChange={(next) => setFilter({ page: 1, score: next })}
        onClearAll={() => setFilter({ page: 1, score: "", province: "" })}
      />

      {query.isPending ? (
        <div role="status" aria-label="Đang tải nguồn hàng" className="space-y-4">
          <SkeletonCard className="h-36" />
          <SkeletonCard className="h-36" />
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
                const isSaved = canSave && savedIds.has(listing.listingId)
                return (
                  <ListingCard
                    key={listing.listingId}
                    id={listing.listingId}
                    title={listing.productName ?? "Nguồn hàng"}
                    isOwnOrganization={isOwnListing(listing)}
                    imageUrl={listing.imageUrls?.find(isShowableProductImage)}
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
                    saved={isSaved}
                    onToggleSave={
                      canSave
                        ? () =>
                            toggleSave.mutate({
                              listingId: listing.listingId,
                              currentlySaved: isSaved,
                            })
                        : undefined
                    }
                  />
                )
              })}
            </div>
          ) : (
            <EmptyState
              title={
                activeFilterCount > 0 || urlQ
                  ? "Không có tin phù hợp với bộ lọc."
                  : "Chưa có nguồn hàng trên trang này"
              }
              description={
                activeFilterCount > 0 || urlQ
                  ? "Thử từ khoá khác hoặc xoá bộ lọc hiện tại."
                  : "Khi có nguồn hàng mở bán, thông tin sẽ xuất hiện tại đây."
              }
              {...(activeFilterCount > 0 || urlQ
                ? {
                    actionLabel: "Xoá lọc",
                    onAction: () => {
                      setSearchInput("")
                      setFilter({ page: 1, score: "", province: "", q: "" })
                    },
                  }
                : page > 1
                  ? {
                      actionLabel: "Về trang đầu",
                      onAction: () => setFilter({ page: 1 }),
                    }
                  : {})}
            />
          )}

          {query.data.totalPages > 1 && page <= query.data.totalPages ? (
            <Pagination
              page={page}
              totalPages={query.data.totalPages}
              onPageChange={(next) => setFilter({ page: next })}
            />
          ) : null}
        </div>
      ) : null}
    </PublicShell>
  )
}
