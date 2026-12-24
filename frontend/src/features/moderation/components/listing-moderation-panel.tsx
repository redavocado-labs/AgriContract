import { useEffect, useState } from "react"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { SearchInput } from "@/shared/ui/search-input"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  listingModerationError,
  type StaffListingRow,
} from "../api/listings"
import { useStaffListings } from "../hooks/use-moderation"
import {
  availableStaffListingAction,
  type StaffListingAction,
} from "../lib/available-actions"
import {
  STAFF_LISTING_STATUS_OPTIONS,
  STAFF_LISTING_SUSPENDED_OPTIONS,
  staffListingStatusLabel,
  staffListingStatusVariant,
} from "../lib/presentation"
import { ListingModerationDialog } from "./listing-moderation-dialog"

export function ListingModerationPanel() {
  const [searchInput, setSearchInput] = useState("")
  const [debouncedQ, setDebouncedQ] = useState("")
  const [status, setStatus] = useState("ALL")
  const [suspendedFilter, setSuspendedFilter] = useState("ALL")
  const [page, setPage] = useState(0)
  const [dialogTarget, setDialogTarget] = useState<{
    listing: StaffListingRow
    action: StaffListingAction
  } | null>(null)

  useEffect(() => {
    const trimmed = searchInput.trim().slice(0, 100)
    const timer = setTimeout(() => {
      setDebouncedQ(trimmed)
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [searchInput])

  const query = useStaffListings({
    q: debouncedQ || undefined,
    status: status === "ALL" ? undefined : status,
    suspended:
      suspendedFilter === "ALL" ? undefined : suspendedFilter === "true",
    page,
    size: 20,
  })

  const items = query.data?.content ?? []
  const hasFilters =
    Boolean(debouncedQ) || status !== "ALL" || suspendedFilter !== "ALL"

  function clearFilters() {
    setSearchInput("")
    setDebouncedQ("")
    setStatus("ALL")
    setSuspendedFilter("ALL")
    setPage(0)
  }

  return (
    <div className="space-y-5">
      <div className="grid gap-3 md:grid-cols-3 md:items-end">
        <div className="flex flex-col">
          <label
            htmlFor="staff-listing-search"
            className="mb-1.5 text-caption text-text-primary"
          >
            Tìm kiếm
          </label>
          <SearchInput
            id="staff-listing-search"
            placeholder="Tìm theo tên hàng, mã tin hoặc mã người bán"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
          />
        </div>
        <SelectDropdown
          id="staff-listing-status"
          label="Trạng thái tin bán"
          value={status}
          options={STAFF_LISTING_STATUS_OPTIONS}
          onChange={(next) => {
            setStatus(next ?? "ALL")
            setPage(0)
          }}
        />
        <SelectDropdown
          id="staff-listing-suspended"
          label="Trạng thái kiểm duyệt"
          value={suspendedFilter}
          options={STAFF_LISTING_SUSPENDED_OPTIONS}
          onChange={(next) => {
            setSuspendedFilter(next ?? "ALL")
            setPage(0)
          }}
        />
      </div>

      {query.data ? (
        <p className="text-caption text-text-secondary">
          {`${query.data.totalElements} tin bán phù hợp`}
        </p>
      ) : null}

      {query.isPending ? (
        <div
          role="status"
          aria-label="Đang tải danh sách tin bán"
          className="space-y-3"
        >
          <Skeleton className="h-24" />
          <Skeleton className="h-24" />
        </div>
      ) : query.isError ? (
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <span>{listingModerationError(query.error)}</span>
            <Button
              type="button"
              variant="outline"
              onClick={() => void query.refetch()}
            >
              <span>Thử lại</span>
            </Button>
          </div>
        </Banner>
      ) : items.length === 0 ? (
        <EmptyState
          title="Không có tin bán nào"
          description="Không tìm thấy tin bán phù hợp với bộ lọc hiện tại."
          actionLabel={hasFilters ? "Xoá lọc" : undefined}
          onAction={hasFilters ? clearFilters : undefined}
        />
      ) : (
        <ul className="divide-y divide-border-soft overflow-hidden rounded-lg border border-border bg-surface">
          {items.map((listing) => {
            const action = availableStaffListingAction(listing)
            return (
              <li
                key={listing.listingId}
                className="flex flex-col gap-3 p-4 lg:flex-row lg:items-center lg:justify-between"
              >
                <div className="min-w-0 space-y-1.5">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="break-words text-body font-semibold text-text-primary">
                      {listing.productName}
                    </span>
                    <StatusBadge
                      variant={staffListingStatusVariant(listing.status)}
                    >
                      {staffListingStatusLabel(listing.status)}
                    </StatusBadge>
                    <StatusBadge
                      variant={listing.suspended ? "danger" : "success"}
                    >
                      {listing.suspended ? "Đang tạm ẩn" : "Đang hiển thị"}
                    </StatusBadge>
                  </div>
                  <div className="flex flex-wrap gap-x-4 gap-y-1 text-caption text-text-secondary">
                    <span className="font-mono">
                      {`Tin ${listing.listingId.slice(0, 8)}`}
                    </span>
                    {listing.sellerOrgName ? (
                      <span>{listing.sellerOrgName}</span>
                    ) : null}
                    <span>{`Đăng lúc ${vietnamTime(listing.createdAt)}`}</span>
                  </div>
                </div>

                <div className="flex items-center gap-2">
                  <Button
                    type="button"
                    variant={action === "suspend" ? "destructive" : "outline"}
                    onClick={() => setDialogTarget({ listing, action })}
                    className="w-full sm:w-auto"
                  >
                    <span>
                      {action === "suspend" ? "Tạm ẩn" : "Hiển thị lại"}
                    </span>
                  </Button>
                </div>
              </li>
            )
          })}
        </ul>
      )}

      {query.data && !query.isError && query.data.totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      ) : null}

      <ListingModerationDialog
        listing={dialogTarget?.listing ?? null}
        action={dialogTarget?.action ?? null}
        onClose={() => setDialogTarget(null)}
      />
    </div>
  )
}
