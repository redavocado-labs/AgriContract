import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { InspectorAssignment } from "../api/inspections"

const statusMeta: Record<
  InspectorAssignment["status"],
  {
    label: string
    variant: "warning" | "success" | "neutral" | "danger"
    icon: string
  }
> = {
  PENDING: {
    label: "Chờ nộp biên bản",
    variant: "warning",
    icon: "pending_actions",
  },
  SUBMITTED: {
    label: "Đã nộp biên bản",
    variant: "success",
    icon: "assignment_turned_in",
  },
  CANCELLED: {
    label: "Đã huỷ",
    variant: "neutral",
    icon: "event_busy",
  },
  EXPIRED: {
    label: "Quá hạn",
    variant: "danger",
    icon: "running_with_errors",
  },
}

export function CompactInspectorAssignmentList({
  rows,
  selected,
  onSelect,
}: {
  rows: InspectorAssignment[]
  selected?: { contractId: string; milestoneId: string }
  onSelect: (assignment: InspectorAssignment) => void
}) {
  if (!rows.length) {
    return (
      <p className="text-sm text-text-secondary">
        Bạn chưa có phân công giám định nào.
      </p>
    )
  }

  return (
    <ul className="divide-y divide-border-soft rounded-md border border-border">
      {rows.map((row) => {
        const status = statusMeta[row.status]
        const active =
          selected?.contractId === row.contractId &&
          selected?.milestoneId === row.milestoneId
        return (
          <li
            key={row.commissionId}
            className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-meta"
          >
            <div className="space-y-0.5">
              <p className="font-mono text-caption font-medium text-text-primary">
                HĐ #{row.contractId.slice(0, 8)} · Đợt #{row.milestoneId.slice(0, 8)}
              </p>
              <p className="text-caption text-text-secondary">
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
                  <span>{active ? "Đang chọn" : "Chọn"}</span>
                </Button>
              )}
            </div>
          </li>
        )
      })}
    </ul>
  )
}

export function InspectorAssignmentRow({
  row,
  onSelect,
}: {
  row: InspectorAssignment
  onSelect: (assignment: InspectorAssignment) => void
}) {
  const status = statusMeta[row.status]
  const isPending = row.status === "PENDING"
  return (
    <ActionRow
      lead={
        <span className="ms text-xl" aria-hidden="true">
          {status.icon}
        </span>
      }
      title={
        <span className="font-mono whitespace-nowrap">
          {`HĐ #${row.contractId.slice(0, 8)} · Đợt #${row.milestoneId.slice(0, 8)}`}
        </span>
      }
      badge={
        <StatusBadge variant={status.variant}>{status.label}</StatusBadge>
      }
      meta={`Hạn nộp ${vietnamTime(row.reportDueAt)}`}
      highlight={isPending}
      cta={isPending ? "Nộp biên bản" : "Xem chi tiết"}
      ctaVariant={isPending ? "default" : "outline"}
      onAction={() => onSelect(row)}
    />
  )
}
