import { useQuery } from "@tanstack/react-query"
import { Link, useNavigate } from "react-router-dom"

import { listFailedMoneyLegs } from "@/features/escrow"
import { listFailedMilestoneFundings } from "@/features/milestones"
import { listCategoriesForReview } from "@/features/moderation"
import { listPlotReviews } from "@/features/plots/api/plot-reviews"
import { plotReviewReasonLabel } from "@/features/plots/lib/presentation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"

export function OperationsPage() {
  const navigate = useNavigate()
  const plotReviewsQuery = useQuery({
    queryKey: ["operations-overview", "plot-reviews"],
    queryFn: ({ signal }) => listPlotReviews(["OPEN", "NEEDS_EVIDENCE"], 0, signal),
    retry: false,
  })
  const failedFundingQuery = useQuery({
    queryKey: ["operations-overview", "failed-fundings"],
    queryFn: ({ signal }) => listFailedMilestoneFundings(0, signal),
    retry: false,
  })
  const failedLegsQuery = useQuery({
    queryKey: ["operations-overview", "failed-legs"],
    queryFn: ({ signal }) => listFailedMoneyLegs({ page: 0, size: 1 }, signal),
    retry: false,
  })
  const pendingCategoriesQuery = useQuery({
    queryKey: ["operations-overview", "pending-categories"],
    queryFn: ({ signal }) =>
      listCategoriesForReview({ status: "PENDING", page: 0, size: 1 }, signal),
    retry: false,
  })

  const openPlotReviewsCount = plotReviewsQuery.data?.totalElements ?? 0
  const failedFundingCount = failedFundingQuery.data?.totalElements ?? 0
  const failedLegsCount = failedLegsQuery.data?.totalElements ?? 0
  const pendingCategoriesCount = pendingCategoriesQuery.data?.totalElements ?? 0
  const oldestItems = plotReviewsQuery.data?.content ?? []

  return (
    <AppPageShell>
      <title>Tổng quan vận hành — AgriContract</title>

      <PageHeader
        title="Hàng đợi hôm nay"
        subtitle="Theo dõi các hàng đợi vận hành và ưu tiên xử lý hồ sơ tồn lâu nhất."
        action={
          <Button
            variant="outline"
            onClick={() => navigate("/operations/remedy")}
          >
            <span>Lệnh tiền lỗi</span>
          </Button>
        }
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-3">
        <Link to="/operations/plot-reviews" className="block">
          <StatTile
            label="Lô đất chờ xem xét"
            value={plotReviewsQuery.isPending ? "…" : openPlotReviewsCount}
            tone={openPlotReviewsCount > 0 ? "warn" : "ok"}
            note="Mở hàng đợi lô đất"
          />
        </Link>
        <Link to="/operations/categories" className="block">
          <StatTile
            label="Danh mục chờ duyệt"
            value={
              pendingCategoriesQuery.isPending
                ? "…"
                : pendingCategoriesQuery.isError
                  ? "—"
                  : pendingCategoriesCount
            }
            tone={pendingCategoriesCount > 0 ? "warn" : "ok"}
            note="Mở hàng đợi danh mục"
          />
        </Link>
        <Link to="/operations/remedy" className="block">
          <StatTile
            label="Lệnh tiền cần gửi lại"
            value={
              failedLegsQuery.isPending
                ? "…"
                : failedLegsQuery.isError
                  ? "—"
                  : failedLegsCount
            }
            tone={failedLegsCount > 0 ? "fail" : "ok"}
            note="Mở hàng đợi lệnh tiền lỗi"
          />
        </Link>
        <Link to="/operations/kyc" className="block">
          <StatTile
            label="Hồ sơ KYC chờ duyệt"
            value="—"
            note="Mở hàng đợi KYC"
          />
        </Link>
        <Link to="/operations/milestone-funding" className="block">
          <StatTile
            label="Đợt khoá tiền thất bại"
            value={failedFundingQuery.isPending ? "…" : failedFundingCount}
            tone={failedFundingCount > 0 ? "fail" : "ok"}
            note="Mở hàng đợi khoá tiền"
          />
        </Link>
      </div>

      <section className="overflow-hidden rounded-lg border border-border bg-surface">
        <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center border-b border-border-soft px-5 py-4">
          <h2 className="text-h2 font-bold text-text-primary">
            Việc cũ nhất trên mọi hàng đợi
          </h2>
          <Link
            to="/operations/plot-reviews"
            className="text-meta font-semibold text-primary hover:underline"
          >
            Xem hàng đợi lô đất
          </Link>
        </div>

        {plotReviewsQuery.isPending ? (
          <div className="space-y-3 p-5" role="status" aria-label="Đang tải hàng đợi">
            <Skeleton className="h-20" />
            <Skeleton className="h-20" />
          </div>
        ) : plotReviewsQuery.isError ? (
          <div className="p-5">
            <ErrorState
              error={plotReviewsQuery.error}
              title="Chưa tải được hàng đợi vận hành"
              onRetry={() => void plotReviewsQuery.refetch()}
            />
          </div>
        ) : oldestItems.length === 0 ? (
          <div className="p-5">
            <EmptyState
              plain
              icon="task_alt"
              title="Không có hồ sơ tồn đọng"
              description="Tất cả hồ sơ lô đất hiện đã được xử lý."
            />
          </div>
        ) : (
          <div className="divide-y divide-border-soft">
            {oldestItems.map((item) => (
              <ActionRow
                key={item.reviewId}
                lead={<span className="ms text-xl">map</span>}
                title={item.householdLabel}
                badge={item.reasons.map((r) => plotReviewReasonLabel[r]).join(" · ")}
                tone="warning"
                meta={`Mở lúc ${vietnamTime(item.openedAt)}`}
                cta="Xem hồ sơ"
                to={`/operations/plot-reviews/${encodeURIComponent(item.reviewId)}`}
              />
            ))}
          </div>
        )}
      </section>
    </AppPageShell>
  )
}
