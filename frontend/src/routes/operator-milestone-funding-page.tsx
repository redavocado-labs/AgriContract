import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link, useNavigate } from "react-router-dom"
import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { contractError } from "@/features/contracts"
import {
  fundingFailureReasonLabel,
  listFailedMilestoneFundings,
  type FailedFundingItem,
} from "@/features/milestones"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

const detailLink = (row: FailedFundingItem) =>
  `/contracts/${encodeURIComponent(row.contractId)}/milestones/${encodeURIComponent(row.milestoneId)}`

const columns: DataTableColumn<FailedFundingItem>[] = [
  {
    key: "contract",
    header: "Hợp đồng / Đợt",
    render: (row) => (
      <div className="space-y-0.5">
        <div className="font-mono text-xs">{row.contractId.slice(0, 8)}</div>
        <div className="text-sm font-medium">Đợt {row.milestoneIndex}</div>
      </div>
    ),
  },
  {
    key: "amount",
    header: "Số tiền đợt",
    width: "0.9fr",
    render: (row) =>
      row.batchAmount ? (
        <MoneyDisplay amount={row.batchAmount} className="text-sm" />
      ) : (
        "Chưa chốt"
      ),
  },
  {
    key: "reason",
    header: "Lý do lỗi",
    width: "1.4fr",
    render: (row) => fundingFailureReasonLabel(row.failureReason),
  },
  {
    key: "deadline",
    header: "Hạn khắc phục",
    render: (row) =>
      row.curePaused ? (
        <StatusBadge variant="info">Tạm dừng (lỗi hệ thống)</StatusBadge>
      ) : (
        <span className="text-xs">{vietnamTime(row.cureDeadline)}</span>
      ),
  },
  {
    key: "action",
    header: "Thao tác",
    render: (row) => (
      <Link className="text-sm font-medium text-primary underline" to={detailLink(row)}>
        Mở chi tiết đợt
      </Link>
    ),
  },
]

export function OperatorMilestoneFundingPage() {
  const [page, setPage] = useState(0)
  const navigate = useNavigate()
  const { userId, roles } = useAuthStore()
  const isOperator = roles.includes("OPERATOR")
  const query = useQuery({
    queryKey: ["operations", "milestone-funding", userId, page],
    queryFn: ({ signal }) => listFailedMilestoneFundings(page, signal),
    enabled: isOperator && !!userId,
    retry: false,
  })
  const items = query.data?.content ?? []

  return (
    <ContractsLayout
      title="Đợt nộp tiền thất bại"
      crumbs={[{ label: "Vận hành" }, { label: "Khoá tiền đợt lỗi" }]}
    >
      <p className="text-sm text-text-secondary">
        Danh sách các đợt giao đang ở trạng thái khoá tiền thất bại. Mở chi tiết từng đợt để xem lý do, hạn khắc phục và gửi lệnh thử khoá lại.
      </p>
      {query.isPending ? (
        <Skeleton className="h-64" />
      ) : query.isError ? (
        parseApiError(query.error).status === 403 ? (
          <EmptyState
            icon="lock"
            title="Bạn không có quyền truy cập hàng đợi này"
            description="Chỉ nhân viên vận hành (OPERATOR) mới xem và thử khoá lại tiền đợt lỗi."
          />
        ) : (
          <EmptyState
            variant="error"
            title="Chưa tải được danh sách đợt nộp tiền thất bại"
            description={contractError(query.error)}
            actionLabel="Thử lại"
            onAction={() => void query.refetch()}
          />
        )
      ) : !items.length ? (
        <EmptyState
          icon="task_alt"
          title="Không có đợt nào khoá tiền thất bại"
          description="Khi có đợt khoá tiền không thành công sau các lần thử tự động, hồ sơ sẽ hiện ở đây."
        />
      ) : (
        <>
          <DataTable
            className="hidden xl:block"
            columns={columns}
            rows={items}
            rowKey={(row) => row.milestoneId}
          />
          <div className="space-y-3 xl:hidden">
            {items.map((row) => (
              <RecordCard
                key={row.milestoneId}
                code={`HĐ ${row.contractId.slice(0, 8)} · Đợt ${row.milestoneIndex}`}
                badge={
                  <StatusBadge variant={row.curePaused ? "info" : "danger"}>
                    {row.curePaused ? "Tạm dừng" : "Chờ khắc phục"}
                  </StatusBadge>
                }
                highlight={
                  row.batchAmount ? <MoneyDisplay amount={row.batchAmount} /> : undefined
                }
                rows={[
                  {
                    label: "Lý do",
                    value: fundingFailureReasonLabel(row.failureReason),
                  },
                  {
                    label: "Hạn khắc phục",
                    value: row.curePaused
                      ? "Tạm dừng (lỗi kỹ thuật)"
                      : vietnamTime(row.cureDeadline),
                  },
                ]}
                chevron
                onClick={() => navigate(detailLink(row))}
              />
            ))}
          </div>
          {query.data.totalPages > 1 && (
            <Pagination
              page={page + 1}
              totalPages={query.data.totalPages}
              onPageChange={(p) => setPage(p - 1)}
            />
          )}
        </>
      )}
    </ContractsLayout>
  )
}
