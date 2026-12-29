import { useState } from "react"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { ReputationAction } from "../api/governance"
import { useReputationActions } from "../hooks/use-reputation-governance"
import { reputationErrorMessage } from "../lib/errors"
import {
  ACTION_STATUS_META,
  ACTION_TYPE_LABEL,
  computeTotalPages,
  formatActionTarget,
} from "../lib/governance"

export function MyProposalsTab() {
  const [page, setPage] = useState(0)
  const query = useReputationActions({ mine: true, page }, true)

  if (query.isPending) return <SkeletonPanel className="h-64" />
  if (query.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void query.refetch()}
      >
        {reputationErrorMessage(query.error)}
      </Banner>
    )

  const rows = query.data?.content ?? []
  if (rows.length === 0)
    return (
      <EmptyState
        title="Bạn chưa có đề xuất nào"
        description="Các đề xuất gỡ khoá uy tín hoặc gỡ cờ rủi ro do bạn tạo sẽ hiển thị tại đây."
      />
    )

  const columns: DataTableColumn<ReputationAction>[] = [
    {
      key: "type",
      header: "Loại đề xuất",
      width: "1fr",
      render: (row) => ACTION_TYPE_LABEL[row.actionType],
    },
    {
      key: "target",
      header: "Đối tượng",
      width: "1.4fr",
      render: (row) => (
        <span className="text-xs">
          {formatActionTarget(row)}
        </span>
      ),
    },
    {
      key: "reason",
      header: "Lý do đề xuất",
      width: "1.2fr",
      render: (row) => <span className="text-xs">{row.reason}</span>,
    },
    {
      key: "status",
      header: "Trạng thái",
      width: "0.8fr",
      render: (row) => {
        const meta = ACTION_STATUS_META[row.status]
        return <StatusBadge variant={meta.variant}>{meta.label}</StatusBadge>
      },
    },
    {
      key: "decision",
      header: "Người duyệt / ghi chú",
      width: "1.3fr",
      render: (row) =>
        row.decidedBy ? (
          <div className="space-y-0.5 text-xs">
            <p className="text-text-primary" title={row.decidedBy}>
              {`Trọng tài ${row.decidedBy.slice(0, 8)}`}
            </p>
            {row.decisionNote && (
              <p className="text-text-secondary">{row.decisionNote}</p>
            )}
          </div>
        ) : (
          <span className="text-xs text-text-secondary">Chờ trọng tài</span>
        ),
    },
    {
      key: "dates",
      header: "Thời gian",
      width: "1.1fr",
      render: (row) => (
        <div className="space-y-0.5 text-xs text-text-secondary">
          <p>Gửi: {vietnamDateTimeShort(row.proposedAt)}</p>
          {row.decidedAt && <p>Duyệt: {vietnamDateTimeShort(row.decidedAt)}</p>}
        </div>
      ),
    },
  ]

  const totalPages = computeTotalPages(
    query.data.totalElements,
    query.data.size
  )

  return (
    <div className="space-y-4">
      <DataTable
        className="hidden md:block"
        columns={columns}
        rows={rows}
        rowKey={(row) => row.actionId}
      />
      <div className="space-y-3 md:hidden">
        {rows.map((row) => {
          const meta = ACTION_STATUS_META[row.status]
          return (
            <RecordCard
              key={row.actionId}
              code={ACTION_TYPE_LABEL[row.actionType]}
              subtitle={formatActionTarget(row)}
              badge={<StatusBadge variant={meta.variant}>{meta.label}</StatusBadge>}
              rows={[
                { label: "Lý do", value: row.reason },
                { label: "Ngày đề xuất", value: vietnamDateTimeShort(row.proposedAt) },
                ...(row.decidedBy
                  ? [
                      { label: "Người duyệt", value: `Trọng tài ${row.decidedBy.slice(0, 8)}` },
                      { label: "Ghi chú", value: row.decisionNote ?? "—" },
                    ]
                  : []),
              ]}
            />
          )
        })}
      </div>
      {totalPages > 1 && (
        <Pagination
          page={page + 1}
          totalPages={totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      )}
    </div>
  )
}
