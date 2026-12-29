import { Link, useNavigate } from "react-router-dom"

import { ActionRow } from "@/shared/ui/action-row"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SkeletonRow } from "@/shared/ui/skeleton"
import type { Contract } from "../types/contract"
import { counterpartyName } from "../types/presentation"

export type WorkspaceFilter = "all" | "urgent" | "active"

interface WorkspaceWorkQueueProps {
  activeRole: "BUYER" | "SELLER"
  isSeller: boolean
  filter: WorkspaceFilter
  onFilterChange: (next: WorkspaceFilter) => void
  openCount: number
  urgentCount: number
  activeCount: number
  visibleItems: Contract[]
  isPending: boolean
  isError: boolean
  error: unknown
  onRetry: () => void
}

export function WorkspaceWorkQueue({
  activeRole,
  isSeller,
  filter,
  onFilterChange,
  openCount,
  urgentCount,
  activeCount,
  visibleItems,
  isPending,
  isError,
  error,
  onRetry,
}: WorkspaceWorkQueueProps) {
  const navigate = useNavigate()
  // No number until it is known: "(0)" would read as "nothing to do".
  const withCount = (label: string, count: number) =>
    isPending || isError ? label : `${label} (${count})`

  return (
    <section className="overflow-hidden rounded-lg border border-border bg-surface">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border-soft px-5 py-4">
        <div className="space-y-0.5">
          <h2 className="text-h2 font-bold text-text-primary">
            Danh sách công việc
          </h2>
          <p className="text-caption text-text-secondary">
            Hợp đồng chờ ký được đưa lên đầu để bạn xử lý trước.
          </p>
        </div>
        <SegmentedControl
          aria-label="Lọc danh sách công việc"
          value={filter}
          onChange={(next) => onFilterChange(next as WorkspaceFilter)}
          options={[
            { key: "all", label: withCount("Tất cả", openCount) },
            { key: "urgent", label: withCount("Cần ký", urgentCount) },
            { key: "active", label: withCount("Đang chạy", activeCount) },
          ]}
        />
      </div>

      {isPending ? (
        <div
          className="space-y-3 p-5"
          role="status"
          aria-label="Đang tải việc cần làm"
        >
          <SkeletonRow className="h-20" />
          <SkeletonRow className="h-20" />
        </div>
      ) : isError ? (
        <div className="p-5">
          <ErrorState
            error={error}
            title="Chưa tải được danh sách việc cần làm"
            onRetry={onRetry}
          />
        </div>
      ) : visibleItems.length === 0 ? (
        <div className="p-5">
          <EmptyState
            plain
            icon="task_alt"
            title="Không có hợp đồng nào trong mục này."
            description="Khi có hợp đồng chờ ký, khoá cọc hoặc giao hàng, công việc sẽ hiện ở đây."
            actionLabel={isSeller ? "Xem hợp đồng" : "Tìm nguồn hàng"}
            onAction={() => navigate(isSeller ? "/contracts" : "/listings")}
          />
        </div>
      ) : (
        <div className="divide-y divide-border-soft">
          {visibleItems.map((item) => {
            const partner = counterpartyName(item, activeRole)
            const needsSign =
              item.status === "OFFERED" || item.status === "NEGOTIATING"
            const milestoneCount = item.milestones.length
            const metaParts = [
              item.productName ? partner : null,
              milestoneCount > 0 ? `${milestoneCount} đợt giao` : null,
              `Mã ${item.id.slice(0, 8)}`,
            ].filter(Boolean)

            return (
              <ActionRow
                key={item.id}
                lead={
                  <span className="ms text-xl">
                    {needsSign ? "draw" : "description"}
                  </span>
                }
                title={item.productName ?? partner}
                meta={metaParts.join(" · ")}
                badge={
                  needsSign
                    ? "Chờ xem & ký"
                    : item.status === "SIGNED"
                      ? "Đã ký · Chờ khoá cọc"
                      : item.status === "ACTIVATION_FAILED"
                        ? "Lỗi khoá cọc"
                        : "Đang thực hiện"
                }
                tone={
                  needsSign
                    ? "warning"
                    : item.status === "SIGNED"
                      ? "locked"
                      : item.status === "ACTIVATION_FAILED"
                        ? "danger"
                        : "success"
                }
                cta={needsSign ? "Xem & ký" : "Mở hợp đồng"}
                ctaVariant={needsSign ? "default" : "outline"}
                to={
                  needsSign
                    ? `/contracts/${encodeURIComponent(item.id)}?tab=sign`
                    : `/contracts/${encodeURIComponent(item.id)}`
                }
              />
            )
          })}
        </div>
      )}

      {openCount > 0 ? (
        <div className="border-t border-border-soft bg-surface-subtle px-5 py-3 text-right">
          <Link
            to="/contracts"
            className="text-meta font-semibold text-primary hover:underline"
          >
            Xem toàn bộ danh sách hợp đồng →
          </Link>
        </div>
      ) : null}
    </section>
  )
}
