import { useState } from "react"

import { provinceNameByCode, useProvinces } from "@/features/listings"
import { PlotRow, type PlotEudrStatus } from "@/features/plots"
import type { PlotRegistryItem } from "@/features/seller-catalog/api/catalog"
import { AddPlotModal } from "@/features/seller-catalog/components/add-plot-modal"
import { useMyPlots } from "@/features/seller-catalog/hooks/use-seller-catalog"
import { plotStatusLabels } from "@/features/seller-catalog/lib/plot-labels"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { cn } from "@/shared/lib/utils"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonRow } from "@/shared/ui/skeleton"

type PlotFilter = "ALL" | "PASS" | "VERIFYING" | "NOT_PASS"

function mapPlotEudr(item: PlotRegistryItem): PlotEudrStatus {
  if (item.geoRiskLevel === "LOW_RISK" && item.geoVerificationStatus === "CHECKED") {
    return "PASS"
  }
  if (item.geoRiskLevel === "HIGH_RISK") return "NOT_PASS"
  if (item.geoVerificationStatus === "PENDING") return "VERIFYING"
  return "INCONCLUSIVE"
}

const FILTERS: { key: PlotFilter; label: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "PASS", label: "Đạt sàng lọc rừng" },
  { key: "VERIFYING", label: "Đang xác minh" },
  { key: "NOT_PASS", label: "Chưa đạt EUDR" },
]

export function SellerPlotsPage() {
  const [page, setPage] = useState(0)
  const [filter, setFilter] = useState<PlotFilter>("ALL")
  const [search, setSearch] = useState("")
  const [filterOpen, setFilterOpen] = useState(false)
  const [addOpen, setAddOpen] = useState(false)
  const query = useMyPlots(page)
  const provincesQuery = useProvinces()

  const allItems = query.data?.content ?? []
  const normalizedSearch = search.trim().toLowerCase()
  const items = allItems.filter((item) => {
    if (filter !== "ALL" && mapPlotEudr(item) !== filter) return false
    if (!normalizedSearch) return true
    const provinceLabel = provinceNameByCode(
      provincesQuery.data,
      item.declaredProvince
    )
    return (
      item.householdLabel.toLowerCase().includes(normalizedSearch) ||
      item.registryEntryId.toLowerCase().includes(normalizedSearch) ||
      provinceLabel.toLowerCase().includes(normalizedSearch)
    )
  })
  const activeFilterLabel = FILTERS.find((f) => f.key === filter)?.label
  const chips: FilterChip[] =
    filter !== "ALL" && activeFilterLabel
      ? [{ key: "eudr", label: activeFilterLabel, removable: true }]
      : []
  const needsAttention = allItems.some(
    (item) => mapPlotEudr(item) === "NOT_PASS" || mapPlotEudr(item) === "VERIFYING"
  )

  return (
    <AppPageShell>
      <title>Lô đất của tôi — AgriContract</title>

      <PageHeader
        title="Lô đất của tôi"
        subtitle="Quản lý ranh giới vùng trồng và trạng thái sàng lọc rừng cho các tin bán cà phê."
        action={
          <Button size="lg" onClick={() => setAddOpen(true)}>
            <span>Thêm lô đất</span>
          </Button>
        }
      />

      {needsAttention ? (
        <NextStep
          tone="warn"
          heading="Có lô đất đang chờ xác minh hoặc cần bổ sung tài liệu"
          detail="Mở chi tiết từng lô để xem 3 lớp kiểm tra và bổ sung trích lục địa chính hoặc ảnh thực địa."
          cta="Lọc lô đang xác minh"
          onAction={() => setFilter("VERIFYING")}
        />
      ) : null}

      <FilterBar
        searchPlaceholder="Tìm theo tên lô, mã lô hoặc tỉnh..."
        searchValue={search}
        onSearchChange={setSearch}
        activeFilterCount={filter !== "ALL" ? 1 : 0}
        onFilterClick={() => setFilterOpen(true)}
        chips={chips}
        onChipRemove={(key) => {
          if (key === "eudr") setFilter("ALL")
        }}
        resultsSummary={
          allItems.length > 0
            ? `Hiển thị ${items.length} / ${allItems.length} lô đất`
            : undefined
        }
      />

      <BottomSheet
        open={filterOpen}
        onOpenChange={setFilterOpen}
        title="Lọc lô đất theo sàng lọc rừng"
      >
        <div className="space-y-4">
          <SelectDropdown
            id="seller-plot-eudr"
            label="Trạng thái EUDR"
            value={filter}
            options={FILTERS.map((f) => ({ value: f.key, label: f.label }))}
            onChange={(value) => setFilter((value as PlotFilter) ?? "ALL")}
          />
          <div className="flex justify-end gap-2 pt-2">
            {filter !== "ALL" ? (
              <Button variant="outline" onClick={() => setFilter("ALL")}>
                <span>Xoá lọc</span>
              </Button>
            ) : null}
            <Button onClick={() => setFilterOpen(false)}>
              <span>Áp dụng</span>
            </Button>
          </div>
        </div>
      </BottomSheet>

      <section className="overflow-hidden rounded-lg border border-border bg-surface">
        <div className="no-scrollbar flex gap-2 overflow-x-auto border-b border-border-soft px-5 py-3">
          {FILTERS.map((f) => (
            <button
              key={f.key}
              type="button"
              onClick={() => setFilter(f.key)}
              className={cn(
                "min-h-11 shrink-0 rounded-full px-4 text-meta font-semibold whitespace-nowrap transition-colors",
                filter === f.key
                  ? "bg-primary-tint text-primary"
                  : "bg-surface-muted text-text-secondary hover:text-text-primary"
              )}
            >
              {f.label}
            </button>
          ))}
        </div>

        {query.isPending ? (
          <div className="space-y-3 p-5" role="status" aria-label="Đang tải danh sách lô đất">
            <SkeletonRow className="h-20" />
            <SkeletonRow className="h-20" />
          </div>
        ) : query.isError ? (
          <div className="p-5">
            <ErrorState
              error={query.error}
              title="Chưa tải được danh sách lô đất"
              onRetry={() => void query.refetch()}
            />
          </div>
        ) : items.length === 0 ? (
          <div className="p-5">
            <EmptyState
              plain
              icon="map"
              title={
                allItems.length === 0
                  ? "Bạn chưa có lô đất nào. Mỗi tin bán cần ít nhất một lô đã kiểm tra."
                  : "Không có lô đất phù hợp với bộ lọc."
              }
              description={
                allItems.length === 0
                  ? "Thêm lô đất bằng ghim GPS hoặc tệp ranh giới KML để gắn vào tin bán."
                  : "Chọn bộ lọc khác để xem các lô đất còn lại."
              }
              actionLabel={allItems.length === 0 ? "Thêm lô đất" : "Xem tất cả"}
              onAction={() =>
                allItems.length === 0 ? setAddOpen(true) : setFilter("ALL")
              }
            />
          </div>
        ) : (
          <div className="divide-y divide-border-soft">
            {items.map((item) => (
              <PlotRow
                key={item.registryEntryId}
                name={item.householdLabel}
                province={provinceNameByCode(
                  provincesQuery.data,
                  item.declaredProvince
                )}
                areaHectares={item.areaHectares}
                eudrStatus={mapPlotEudr(item)}
                sourceLabel={item.source === "KML_IMPORT" ? "Đa giác KML" : "Ghim GPS"}
                labels={plotStatusLabels(item)}
                to={`/seller/plots/${encodeURIComponent(item.registryEntryId)}`}
              />
            ))}
          </div>
        )}
      </section>

      {query.data && query.data.totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      ) : null}

      <AddPlotModal open={addOpen} onClose={() => setAddOpen(false)} />
    </AppPageShell>
  )
}
