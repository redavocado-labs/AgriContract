import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SkeletonRow } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  CATEGORY_STATUS_LABEL,
  type CategoryStatus,
} from "../api/catalog"
import { useMyCategoryProposals } from "../hooks/use-seller-inventory"

const BADGE_VARIANT: Record<
  CategoryStatus,
  "warning" | "success" | "danger" | "neutral"
> = {
  PENDING: "warning",
  APPROVED: "success",
  REJECTED: "danger",
  ARCHIVED: "neutral",
}

export function MyCategoryProposalsCard() {
  const query = useMyCategoryProposals()
  const items = query.data ?? []

  return (
    <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
      <div className="space-y-1">
        <h2 className="text-h3 font-bold text-text-primary">
          Đề xuất danh mục của tôi
        </h2>
        <p className="text-caption text-text-secondary">
          Theo dõi trạng thái xét duyệt các danh mục bạn đã đề xuất cho Bộ phận
          vận hành.
        </p>
      </div>

      {query.isPending ? (
        <div role="status" aria-label="Đang tải đề xuất danh mục" className="space-y-2">
          <SkeletonRow className="h-12" />
          <SkeletonRow className="h-12" />
        </div>
      ) : query.isError ? (
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>Không tải được danh sách đề xuất danh mục.</span>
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
        <p className="text-caption text-text-secondary">
          Bạn chưa gửi đề xuất danh mục nào.
        </p>
      ) : (
        <ul className="divide-y divide-border-soft rounded-md border border-border-soft">
          {items.map((item) => (
            <li key={item.categoryId} className="space-y-1 px-4 py-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="break-words text-body-sm font-semibold text-text-primary">
                  {item.name}
                </span>
                <StatusBadge variant={BADGE_VARIANT[item.status]}>
                  {CATEGORY_STATUS_LABEL[item.status]}
                </StatusBadge>
              </div>
              {item.rejectionReason ? (
                <p className="break-words text-caption text-danger">
                  {`Lý do từ chối: ${item.rejectionReason}`}
                </p>
              ) : null}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
