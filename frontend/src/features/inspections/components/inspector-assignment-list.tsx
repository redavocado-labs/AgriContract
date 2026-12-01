import { useQuery } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  listInspectorAssignments,
  type InspectorAssignment,
} from "../api/inspections"

const statusLabel: Record<
  InspectorAssignment["status"],
  { label: string; variant: "warning" | "success" | "neutral" | "danger" }
> = {
  PENDING: { label: "Chờ nộp biên bản", variant: "warning" },
  SUBMITTED: { label: "Đã nộp", variant: "success" },
  CANCELLED: { label: "Đã huỷ", variant: "neutral" },
  EXPIRED: { label: "Quá hạn", variant: "danger" },
}

/** issue 749: the inspector picks one of their own assignments instead of typing ids. */
export function InspectorAssignmentList({
  selected,
  onSelect,
}: {
  selected?: { contractId: string; milestoneId: string }
  onSelect: (assignment: InspectorAssignment) => void
}) {
  const query = useQuery({
    queryKey: ["inspector", "assignments"],
    queryFn: ({ signal }) => listInspectorAssignments(signal),
    retry: false,
  })

  if (query.isPending) return <Skeleton className="h-24" />
  if (query.isError)
    return (
      <Banner variant="danger">
        {parseApiError(query.error).status === 403
          ? "Chỉ giám định viên (INSPECTOR) mới xem được danh sách phân công."
          : "Chưa tải được danh sách phân công. Vẫn có thể nhập mã hợp đồng và mã đợt giao bên dưới."}
      </Banner>
    )
  const rows = [...query.data].sort((a, b) =>
    a.status === b.status
      ? Date.parse(a.reportDueAt) - Date.parse(b.reportDueAt)
      : a.status === "PENDING"
        ? -1
        : b.status === "PENDING"
          ? 1
          : 0
  )
  if (!rows.length)
    return (
      <p className="text-sm text-text-secondary">
        Bạn chưa có phân công giám định nào.
      </p>
    )
  return (
    <ul className="divide-y divide-border rounded-sm border border-border">
      {rows.map((row) => {
        const status = statusLabel[row.status]
        const active =
          selected?.contractId === row.contractId &&
          selected?.milestoneId === row.milestoneId
        return (
          <li
            key={row.commissionId}
            className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-sm"
          >
            <div className="space-y-0.5">
              <p className="font-mono text-xs">
                HĐ #{row.contractId.slice(0, 8)} · Đợt #
                {row.milestoneId.slice(0, 8)}
              </p>
              <p className="text-xs text-text-secondary">
                Hạn nộp {vietnamTime(row.reportDueAt)}
              </p>
            </div>
            <div className="flex items-center gap-2">
              <StatusBadge variant={status.variant}>{status.label}</StatusBadge>
              {row.status === "PENDING" && (
                <Button
                  type="button"
                  variant={active ? "default" : "outline"}
                  onClick={() => onSelect(row)}
                  aria-pressed={active}
                >
                  {active ? "Đang chọn" : "Chọn"}
                </Button>
              )}
            </div>
          </li>
        )
      })}
    </ul>
  )
}
