import { useState } from "react"
import { useQuery } from "@tanstack/react-query"

import { contractError } from "@/features/contracts"
import {
  fundingFailureReasonLabel,
  listFailedMilestoneFundings,
} from "@/features/milestones"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton } from "@/shared/ui/skeleton"

export function OperatorMilestoneFundingPage() {
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: ["operator", "failed-milestone-fundings", page],
    queryFn: ({ signal }) => listFailedMilestoneFundings(page, signal),
    retry: false,
  })
  const items = query.data?.content ?? []

  return (
    <AppPageShell crumbs={[]}>
      <title>Đợt khoá tiền thất bại — AgriContract</title>

      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Đợt khoá tiền thất bại" },
        ]}
        title="Đợt khoá tiền thất bại"
        subtitle="Theo dõi các đợt giao chưa khoá được tiền hàng và hạn khắc phục của bên mua."
      />

      {query.isPending ? (
        <div className="space-y-3" role="status" aria-label="Đang tải danh sách đợt khoá tiền lỗi">
          <Skeleton className="h-24" />
          <Skeleton className="h-24" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách đợt khoá tiền thất bại"
          description={contractError(query.error)}
          forbiddenTitle="Bạn không có quyền xem hàng đợi khoá tiền"
          forbiddenDescription="Chỉ tài khoản Bộ phận vận hành mới truy cập được hàng đợi này."
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="task_alt"
          title="Không có đợt nào khoá tiền thất bại"
          description="Tất cả các đợt giao đang đến hạn đã được khoá tiền thành công."
        />
      ) : (
        <section className="overflow-hidden rounded-lg border border-border bg-surface divide-y divide-border-soft">
          {items.map((row) => (
            <ActionRow
              key={row.milestoneId}
              lead={<span className="ms text-xl">account_balance_wallet</span>}
              title={`HĐ ${row.contractId.slice(0, 8)} · Đợt ${row.milestoneIndex}`}
              badge={fundingFailureReasonLabel(row.fundingFailureReason)}
              tone="danger"
              meta={
                <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span>{`${row.buyerOrgName} → ${row.sellerOrgName}`}</span>
                  <span>·</span>
                  <MoneyDisplay amount={row.batchAmount} />
                </span>
              }
              due={
                row.fundingCure?.deadline
                  ? `Hạn khắc phục: ${vietnamTime(row.fundingCure.deadline)}`
                  : undefined
              }
              dueTone={row.fundingCure?.status === "BREACH_DECIDED" ? "fail" : "warn"}
              cta="Mở đợt giao"
              to={`/contracts/${encodeURIComponent(row.contractId)}/milestones/${encodeURIComponent(row.milestoneId)}`}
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
