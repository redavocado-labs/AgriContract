import { useState } from "react"
import { useQuery } from "@tanstack/react-query"

import { contractError } from "@/features/contracts"
import { displayKg, listForceMajeureQueue } from "@/features/milestones"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SkeletonCard } from "@/shared/ui/skeleton"

export function ArbitratorForceMajeurePage() {
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: ["arbitrator", "force-majeure-queue", page],
    queryFn: ({ signal }) => listForceMajeureQueue(page, signal),
    retry: false,
  })
  const items = query.data?.content ?? []

  return (
    <AppPageShell crumbs={[]}>
      <title>Hồ sơ bất khả kháng — AgriContract</title>

      <PageHeader
        crumbs={[
          { label: "Tranh chấp", to: "/disputes" },
          { label: "Bất khả kháng chờ xét" },
        ]}
        title="Hồ sơ bất khả kháng chờ xét"
        subtitle="Xem chứng cứ sự kiện bất khả kháng và ra kết luận cho từng đợt giao."
      />

      {query.isPending ? (
        <div className="space-y-3" role="status" aria-label="Đang tải hồ sơ bất khả kháng">
          <SkeletonCard className="h-24" />
          <SkeletonCard className="h-24" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách bất khả kháng"
          description={contractError(query.error)}
          forbiddenTitle="Bạn không có quyền xem hàng đợi bất khả kháng"
          forbiddenDescription="Chỉ tài khoản Trọng tài viên mới xét duyệt được hồ sơ bất khả kháng."
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="task_alt"
          title="Không có hồ sơ bất khả kháng nào chờ xét"
          description="Khi người bán khai báo bất khả kháng cho một đợt giao, hồ sơ sẽ xuất hiện tại đây."
        />
      ) : (
        <section className="overflow-hidden rounded-lg border border-border bg-surface divide-y divide-border-soft">
          {items.map((row) => (
            <ActionRow
              key={row.forceMajeureClaimId}
              lead={<span className="ms text-xl">thunderstorm</span>}
              title={`HĐ ${row.contractId.slice(0, 8)} · Đợt ${row.milestoneIndex} · Lần ${row.claimNumber}`}
              badge="Chờ xét bất khả kháng"
              tone="warning"
              meta={`Còn giao ${displayKg(row.remainingQuantityKg)} / ${displayKg(row.committedQuantity)} kg · Biết sự kiện: ${vietnamTime(row.eventKnownOn)}`}
              due={`Hạn báo: ${vietnamTime(row.reportDeadline)}`}
              dueTone="warn"
              cta="Xem & kết luận"
              ctaVariant="default"
              to={`/contracts/${encodeURIComponent(row.contractId)}/milestones/${encodeURIComponent(row.milestoneId)}`}
              highlight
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
    </AppPageShell>
  )
}
