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

function renderCureCell(cure: FailedFundingItem["fundingCure"]) {
  if (!cure) return <StatusBadge variant="info">Chưa có hạn (lỗi kỹ thuật)</StatusBadge>
  if (cure.status === "PAUSED") return <StatusBadge variant="info">Tạm dừng (lỗi bank/hệ thống)</StatusBadge>
  if (cure.status === "BREACH_DECIDED")
    return <StatusBadge variant="danger">Quá hạn — đã quy lỗi bên mua</StatusBadge>
  return (
    <span className="text-xs">
      {cure.deadline ? vietnamTime(cure.deadline) : "Đang tính hạn"}
    </span>
  )
}

const columns: DataTableColumn<FailedFundingItem>[] = [
  {
    key: "contract",
    header: "Hợp đồng / Đợt",
    width: "1.1fr",
    render: (row) => (
      <div className="space-y-0.5">
        <div className="font-mono text-xs">{row.contractId.slice(0, 8)} · Đợt {row.milestoneIndex}</div>
        <div className="text-xs text-text-secondary">
          Mua: {row.buyerOrgName}
        </div>
        <div className="text-xs text-text-secondary">
          Bán: {row.sellerOrgName}
        </div>
      </div>
    ),
  },
  {
    key: "amount",
    header: "Số tiền đợt",
    width: "0.8fr",
    render: (row) => <MoneyDisplay amount={row.batchAmount} className="text-sm" />,
  },
  {
    key: "reason",
    header: "Lý do lỗi",
    width: "1.1fr",
    render: (row) => fundingFailureReasonLabel(row.fundingFailureReason),
  },
  {
    key: "deadline",
    header: "Hạn khắc phục",
    width: "1.1fr",
    render: (row) => renderCureCell(row.fundingCure),
  },
  {
    key: "action",
    header: "Thao tác",
    width: "0.8fr",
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
  const items = query.data?.items ?? []
  const totalPages = query.data
    ? Math.ceil(query.data.totalElements / query.data.size)
    : 0

  return (
    <ContractsLayout
      title="Đợt nộp tiền thất bại"
      crumbs={[{ label: "Vận hành" }, { label: "Khoá tiền đợt lỗi" }]}
    >
      <p className="text-sm text-text-secondary">
        Danh sách các đợt giao đang ở trạng thái khoá tiền thất bại của hợp đồng đang hiệu lực, sắp xếp theo hạn gần nhất trước. Mở chi tiết từng đợt để xem lý do, hạn khắc phục và gửi lệnh thử khoá lại.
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
            rowKey={(row) => `${row.contractId}:${row.milestoneId}`}
          />
          <div className="space-y-3 xl:hidden">
            {items.map((row) => (
              <RecordCard
                key={`${row.contractId}:${row.milestoneId}`}
                code={`HĐ ${row.contractId.slice(0, 8)} · Đợt ${row.milestoneIndex}`}
                badge={
                  row.fundingCure?.status === "BREACH_DECIDED" ? (
                    <StatusBadge variant="danger">Đã quy lỗi bên mua</StatusBadge>
                  ) : row.fundingCure?.status === "PAUSED" || !row.fundingCure ? (
                    <StatusBadge variant="info">Tạm dừng / kỹ thuật</StatusBadge>
                  ) : (
                    <StatusBadge variant="warning">Đang chờ khắc phục</StatusBadge>
                  )
                }
                highlight={<MoneyDisplay amount={row.batchAmount} />}
                rows={[
                  { label: "Bên mua", value: row.buyerOrgName },
                  { label: "Bên bán", value: row.sellerOrgName },
                  {
                    label: "Lý do",
                    value: fundingFailureReasonLabel(row.fundingFailureReason),
                  },
                  {
                    label: "Hạn khắc phục",
                    value:
                      row.fundingCure?.status === "RUNNING" &&
                      row.fundingCure.deadline
                        ? vietnamTime(row.fundingCure.deadline)
                        : row.fundingCure?.status === "PAUSED"
                          ? "Tạm dừng (lỗi bank/hệ thống)"
                          : row.fundingCure?.status === "BREACH_DECIDED"
                            ? "Quá hạn — đã quy lỗi bên mua"
                            : "Chưa có hạn (lỗi kỹ thuật)",
                  },
                ]}
                chevron
                onClick={() => navigate(detailLink(row))}
              />
            ))}
          </div>
          {totalPages > 1 && (
            <Pagination
              page={page + 1}
              totalPages={totalPages}
              onPageChange={(p) => setPage(p - 1)}
            />
          )}
        </>
      )}
    </ContractsLayout>
  )
}
