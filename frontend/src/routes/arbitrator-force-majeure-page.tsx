import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link, useNavigate } from "react-router-dom"
import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { contractError } from "@/features/contracts"
import {
  listForceMajeureQueue,
  type ForceMajeureQueueItem,
} from "@/features/milestones"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

const detailLink = (row: ForceMajeureQueueItem) =>
  `/contracts/${encodeURIComponent(row.contractId)}/milestones/${encodeURIComponent(row.milestoneId)}`

const columns: DataTableColumn<ForceMajeureQueueItem>[] = [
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
    key: "claimedAt",
    header: "Thời điểm khai",
    render: (row) => (
      <span className="text-xs">{vietnamTime(row.claimedAt)}</span>
    ),
  },
  {
    key: "expectedDeliveryDate",
    header: "Ngày giao dự kiến",
    render: (row) => (
      <span className="text-xs">{vietnamTime(row.expectedDeliveryDate)}</span>
    ),
  },
  {
    key: "status",
    header: "Trạng thái",
    render: () => <StatusBadge variant="warning">Chờ xét bất khả kháng</StatusBadge>,
  },
  {
    key: "action",
    header: "Thao tác",
    render: (row) => (
      <Link className="text-sm font-medium text-primary underline" to={detailLink(row)}>
        Xem bằng chứng &amp; xét duyệt
      </Link>
    ),
  },
]

export function ArbitratorForceMajeurePage() {
  const [page, setPage] = useState(0)
  const navigate = useNavigate()
  const { userId, roles } = useAuthStore()
  const isArbitrator = roles.includes("ARBITRATOR")
  const query = useQuery({
    queryKey: ["arbitration", "force-majeure", userId, page],
    queryFn: ({ signal }) => listForceMajeureQueue(page, signal),
    enabled: isArbitrator && !!userId,
    retry: false,
  })
  const items = query.data?.content ?? []

  return (
    <ContractsLayout
      title="Yêu cầu bất khả kháng chờ xét"
      crumbs={[
        { label: "Tranh chấp", to: "/disputes" },
        { label: "Xét bất khả kháng" },
      ]}
    >
      <p className="text-sm text-text-secondary">
        Mỗi yêu cầu tương ứng với một đợt giao bị ảnh hưởng bởi sự kiện bất khả kháng. Mở chi tiết đợt để xem bằng chứng, thời điểm khai báo và quyết định chấp nhận hoặc bác.
      </p>
      {query.isPending ? (
        <Skeleton className="h-64" />
      ) : query.isError ? (
        parseApiError(query.error).status === 403 ? (
          <EmptyState
            icon="lock"
            title="Bạn không có quyền truy cập danh sách bất khả kháng"
            description="Chỉ Trọng tài viên (ARBITRATOR) mới xem và quyết định yêu cầu bất khả kháng."
          />
        ) : (
          <EmptyState
            variant="error"
            title="Chưa tải được danh sách bất khả kháng"
            description={contractError(query.error)}
            actionLabel="Thử lại"
            onAction={() => void query.refetch()}
          />
        )
      ) : !items.length ? (
        <EmptyState
          icon="task_alt"
          title="Không có yêu cầu bất khả kháng chờ xét"
          description="Khi bên bán khai bất khả kháng cho một đợt giao, hồ sơ sẽ hiện ở đây."
        />
      ) : (
        <>
          <DataTable
            className="hidden xl:block"
            columns={columns}
            rows={items}
            rowKey={(row) => row.forceMajeureClaimId}
          />
          <div className="space-y-3 xl:hidden">
            {items.map((row) => (
              <RecordCard
                key={row.forceMajeureClaimId}
                code={`HĐ ${row.contractId.slice(0, 8)} · Đợt ${row.milestoneIndex}`}
                badge={<StatusBadge variant="warning">Chờ xét</StatusBadge>}
                rows={[
                  { label: "Khai lúc", value: vietnamTime(row.claimedAt) },
                  {
                    label: "Ngày giao dự kiến",
                    value: vietnamTime(row.expectedDeliveryDate),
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
