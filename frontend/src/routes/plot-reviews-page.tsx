import { PageHeader } from "@/shared/ui/page-header"
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { useNavigate, useParams } from "react-router-dom"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import {
  OperatorEudrConclusionForm,
  OperatorEvidencePackagesPanel,
} from "@/features/eudr"
import {
  getPlotReview,
  listPlotReviews,
  type PlotReviewItem,
  type PlotReviewStatus,
} from "@/features/plots/api/plot-reviews"
import { PlotReviewPanel } from "@/features/plots/components/plot-review-panel"
import { plotReviewError } from "@/features/plots/lib/errors"
import {
  formatPercent,
  plotReviewReasonLabel,
  plotReviewStatusLabel,
  plotReviewStatusVariant,
} from "@/features/plots/lib/presentation"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useMediaQuery } from "@/shared/hooks/use-media-query"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { QueueListWithPanel } from "@/shared/ui/queue-list-with-panel"
import { RecordCard } from "@/shared/ui/record-card"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

const filters: Record<"open" | "closed", readonly PlotReviewStatus[]> = {
  open: ["OPEN", "NEEDS_EVIDENCE"],
  closed: ["ACCEPTED", "RISK_CONFIRMED"],
}

const itemSubtitle = (item: PlotReviewItem) =>
  [
    item.reasons.map((reason) => plotReviewReasonLabel[reason]).join(", "),
    item.overlapPercent !== null ? `chồng ${formatPercent(item.overlapPercent)}` : null,
    vietnamTime(item.openedAt).replace(" (giờ Việt Nam)", ""),
  ].filter(Boolean).join(" · ")


/** UC12 (D104): the Operator's queue of overlapping, duplicate and forest-risk plots, oldest first. */
export function PlotReviewsPage() {
  const { reviewId } = useParams()
  const navigate = useNavigate()
  const { userId, roles } = useAuthStore()
  const canReview = roles.includes("OPERATOR")
  // one layout only: the panel holds a map and a form that must not exist twice
  const desktop = useMediaQuery("(min-width: 1024px)")
  const [filter, setFilter] = useState<"open" | "closed">("open")
  const [page, setPage] = useState(0)
  const queue = useQuery({
    queryKey: ["plot-reviews", userId, filter, page],
    queryFn: ({ signal }) => listPlotReviews(filters[filter], page, signal),
    enabled: canReview && !!userId,
    retry: false,
  })
  const detail = useQuery({
    queryKey: ["plot-review", reviewId],
    queryFn: ({ signal }) => getPlotReview(reviewId!, signal),
    enabled: canReview && !!userId && !!reviewId,
    retry: false,
  })
  const open = (id: string) => navigate(`/operations/plot-reviews/${encodeURIComponent(id)}`)
  const items = queue.data?.content ?? []
  const panel = !reviewId ? (
    <EmptyState
      icon="map"
      title="Chọn một lô để xem"
      description="Bản đồ hai lô, phần chồng và bằng chứng của bên bán hiện ở đây."
    />
  ) : detail.isPending ? (
    <SkeletonPanel className="h-96" />
  ) : detail.isError ? (
    <ErrorState
      error={detail.error}
      title="Chưa tải được hồ sơ"
      description={plotReviewError(detail.error)}
      forbiddenTitle="Bạn không có quyền xem hàng chờ xem xét lô"
      forbiddenDescription="Chỉ Bộ phận vận hành mới xử lý được hồ sơ lô đất."
      onRetry={() => void detail.refetch()}
    />
  ) : (
    <div className="space-y-6">
      <PlotReviewPanel key={detail.data.reviewId} review={detail.data} />
      {detail.data.reasons.includes("FOREST_RISK") &&
      (detail.data.status === "OPEN" ||
        detail.data.status === "NEEDS_EVIDENCE") ? (
        <OperatorEudrConclusionForm reviewId={detail.data.reviewId} />
      ) : null}
    </div>
  )

  return (
    <AppPageShell crumbs={[]}>
      <PageHeader
        title="Xem xét lô đất"
        crumbs={
          reviewId
            ? [
                { label: "Xem xét lô đất", to: "/operations/plot-reviews" },
                { label: "Hồ sơ lô" },
              ]
            : []
        }
        subtitle="Lô trùng, chồng với lô của người bán khác hoặc có rủi ro rừng. Kết quả là nhãn cho bên mua, không chặn nguồn hàng."
      />
      <SegmentedControl
        aria-label="Lọc hồ sơ"
        options={[{ key: "open", label: "Đang mở" }, { key: "closed", label: "Đã kết luận" }]}
        value={filter}
        onChange={(key) => {
          setFilter(key as "open" | "closed")
          setPage(0)
        }}
      />
      {queue.isPending ? (
        <div role="status" aria-label="Đang tải hàng chờ" className="grid gap-4 lg:grid-cols-[320px_1fr]">
          <SkeletonPanel className="h-64" />
          <SkeletonPanel className="hidden h-96 lg:block" />
        </div>
      ) : queue.isError ? (
        <ErrorState
          error={queue.error}
          title="Chưa tải được hồ sơ"
          description={plotReviewError(queue.error)}
          forbiddenTitle="Bạn không có quyền xem hàng chờ xem xét lô"
          forbiddenDescription="Chỉ Bộ phận vận hành mới xử lý được hồ sơ lô đất."
          onRetry={() => void queue.refetch()}
        />
      ) : !items.length && !reviewId ? (
        <EmptyState
          icon="task_alt"
          title={filter === "open" ? "Không có lô nào chờ xem xét" : "Chưa có hồ sơ đã kết luận"}
          description="Khi một lô trùng với lô của người bán khác hoặc có rủi ro rừng, hồ sơ sẽ hiện ở đây."
        />
      ) : (
        <>
          {desktop ? (
            <QueueListWithPanel
              items={items.map((item) => ({
                key: item.reviewId,
                title: item.householdLabel,
                subtitle: itemSubtitle(item),
                badge: (
                  <StatusBadge variant={plotReviewStatusVariant[item.status]} className="mt-1">
                    {plotReviewStatusLabel[item.status]}
                  </StatusBadge>
                ),
              }))}
              activeKey={reviewId ?? null}
              onSelect={open}
              detail={panel}
            />
          ) : (
            <div className="space-y-3">
              {reviewId ? (
                <div className="rounded-md border border-border bg-surface p-4">{panel}</div>
              ) : (
                items.map((item) => (
                  <RecordCard
                    key={item.reviewId}
                    code={item.householdLabel}
                    badge={
                      <StatusBadge variant={plotReviewStatusVariant[item.status]}>
                        {plotReviewStatusLabel[item.status]}
                      </StatusBadge>
                    }
                    subtitle={itemSubtitle(item)}
                    chevron
                    onClick={() => open(item.reviewId)}
                  />
                ))
              )}
            </div>
          )}
          {queue.data.totalPages > 1 && !reviewId && (
            <Pagination page={page + 1} totalPages={queue.data.totalPages} onPageChange={(p) => setPage(p - 1)} />
          )}
        </>
      )}

      {!reviewId && canReview ? <OperatorEvidencePackagesPanel /> : null}
    </AppPageShell>
  )
}
