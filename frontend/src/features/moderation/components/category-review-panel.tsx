import { useEffect, useState } from "react"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { SearchInput } from "@/shared/ui/search-input"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import {
  categoryModerationError,
  type CategoryDetail,
  type CategoryStatus,
} from "../api/categories"
import { useCategoriesForReview } from "../hooks/use-moderation"
import {
  availableCategoryActions,
  type CategoryAction,
} from "../lib/available-actions"
import {
  CATEGORY_STATUS_LABELS,
  CATEGORY_STATUS_TABS,
  CATEGORY_STATUS_VARIANTS,
} from "../lib/presentation"
import { CategoryActionDialog } from "./category-action-dialog"

const ACTION_LABELS: Record<CategoryAction, string> = {
  approve: "Duyệt là danh mục cà phê",
  assignCommodity: "Gán ngành cà phê",
  reject: "Từ chối",
  rename: "Đổi tên",
  archive: "Lưu trữ",
  unarchive: "Khôi phục",
}

export function CategoryReviewPanel() {
  const [status, setStatus] = useState<CategoryStatus>("PENDING")
  const [searchInput, setSearchInput] = useState("")
  const [debouncedQ, setDebouncedQ] = useState("")
  const [page, setPage] = useState(0)
  const [dialogTarget, setDialogTarget] = useState<{
    category: CategoryDetail
    action: CategoryAction
  } | null>(null)

  useEffect(() => {
    const trimmed = searchInput.trim().slice(0, 100)
    const timer = setTimeout(() => {
      setDebouncedQ(trimmed)
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [searchInput])

  const query = useCategoriesForReview({
    status,
    q: debouncedQ || undefined,
    page,
    size: 20,
  })

  const items = query.data?.content ?? []

  return (
    <div className="space-y-5">
      <TabsUnderline
        scrollable
        tabs={CATEGORY_STATUS_TABS.map((t) => ({
          key: t.value,
          label: t.label,
        }))}
        value={status}
        onChange={(next) => {
          setStatus(next as CategoryStatus)
          setPage(0)
        }}
      />

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <SearchInput
          placeholder="Tìm theo tên danh mục"
          value={searchInput}
          onChange={(e) => setSearchInput(e.target.value)}
          className="w-full sm:max-w-md"
        />
        {query.data ? (
          <p className="text-caption text-text-secondary">
            {`${query.data.totalElements} danh mục`}
          </p>
        ) : null}
      </div>

      {query.isPending ? (
        <div
          role="status"
          aria-label="Đang tải danh sách danh mục"
          className="space-y-3"
        >
          <SkeletonCard className="h-24" />
          <SkeletonCard className="h-24" />
        </div>
      ) : query.isError ? (
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <span>{categoryModerationError(query.error)}</span>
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
          title="Không có danh mục nào"
          description="Không tìm thấy danh mục phù hợp với trạng thái và từ khoá đang chọn."
          actionLabel={debouncedQ ? "Xoá từ khoá" : undefined}
          onAction={
            debouncedQ
              ? () => {
                  setSearchInput("")
                  setDebouncedQ("")
                  setPage(0)
                }
              : undefined
          }
        />
      ) : (
        <ul className="divide-y divide-border-soft overflow-hidden rounded-lg border border-border bg-surface">
          {items.map((category) => {
            const actions = availableCategoryActions(category)
            return (
              <li
                key={category.categoryId}
                className="flex flex-col gap-3 p-4 lg:flex-row lg:items-center lg:justify-between"
              >
                <div className="min-w-0 space-y-1.5">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="break-words text-body font-semibold text-text-primary">
                      {category.name}
                    </span>
                    <StatusBadge
                      variant={CATEGORY_STATUS_VARIANTS[category.status]}
                    >
                      {CATEGORY_STATUS_LABELS[category.status]}
                    </StatusBadge>
                    {category.commodity === "COFFEE" ? (
                      <StatusBadge variant="info">Cà phê</StatusBadge>
                    ) : category.status === "APPROVED" ? (
                      <StatusBadge variant="warning">Chưa gán ngành</StatusBadge>
                    ) : null}
                  </div>
                  <div className="flex flex-wrap gap-x-4 gap-y-1 text-caption text-text-secondary">
                    {category.createdAt ? (
                      <span>{`Tạo lúc ${vietnamTime(category.createdAt)}`}</span>
                    ) : null}
                    {typeof category.productCount === "number" ? (
                      <span>{`${category.productCount} sản phẩm`}</span>
                    ) : null}
                    {category.proposedByOrgName ? (
                      <span>{`Đề xuất bởi: ${category.proposedByOrgName}`}</span>
                    ) : null}
                  </div>
                  {category.rejectionReason ? (
                    <p className="break-words text-caption text-danger">
                      {`Lý do từ chối: ${category.rejectionReason}`}
                    </p>
                  ) : null}
                </div>

                {actions.length > 0 ? (
                  <div className="flex flex-wrap items-center gap-2 [&>button]:grow sm:[&>button]:grow-0 [&>button:first-child]:w-full sm:[&>button:first-child]:w-auto">
                    {actions.map((action) => (
                      <Button
                        key={action}
                        type="button"
                        variant={
                          action === "approve" || action === "assignCommodity"
                            ? "default"
                            : action === "reject" || action === "archive"
                              ? "destructive"
                              : "outline"
                        }
                        onClick={() => setDialogTarget({ category, action })}
                      >
                        <span>{ACTION_LABELS[action]}</span>
                      </Button>
                    ))}
                  </div>
                ) : null}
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

      <CategoryActionDialog
        category={dialogTarget?.category ?? null}
        action={dialogTarget?.action ?? null}
        onClose={() => setDialogTarget(null)}
      />
    </div>
  )
}
