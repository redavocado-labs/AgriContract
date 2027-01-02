import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import type { DataTableColumn } from "@/shared/ui/data-table"
import { StatusBadge } from "@/shared/ui/status-badge"
import { getDeadLetterAvailableActions } from "../lib/available-actions"
import {
  deadLetterEventTypeLabel,
  deadLetterStatusMeta,
} from "../lib/presentation"
import type {
  DeadLetter,
  DeadLetterActionKind,
  DeadLetterRoleMode,
} from "../types/dead-letter"

export function buildDeadLetterColumns(options: {
  roleMode: DeadLetterRoleMode
  viewerUserId?: string | null
  onSelectDetail: (item: DeadLetter) => void
  onSelectAction: (item: DeadLetter, action: DeadLetterActionKind) => void
}): DataTableColumn<DeadLetter>[] {
  const { roleMode, viewerUserId, onSelectDetail, onSelectAction } = options

  return [
    {
      key: "event",
      header: "Sự kiện & hàng đợi",
      stackPlain: true,
      width: "minmax(210px, 1.2fr)",
      render: (row) => {
        const statusMeta = deadLetterStatusMeta(row.status)
        return (
          <div className="space-y-1.5">
            <p className="break-words font-semibold text-text-primary">
              {deadLetterEventTypeLabel(row.eventType)}
            </p>
            <p className="break-all font-mono text-caption text-text-secondary">
              {row.queue}
            </p>
            <div className="flex flex-wrap items-center gap-1.5">
              <StatusBadge variant={statusMeta.variant}>
                {statusMeta.label}
              </StatusBadge>
              {row.approvalRequired ? (
                <StatusBadge variant="locked">Cần ADMIN duyệt</StatusBadge>
              ) : null}
            </div>
          </div>
        )
      },
    },
    {
      key: "failureCount",
      header: "Số lần lỗi",
      width: "minmax(96px, 0.55fr)",
      align: "right",
      render: (row) => (
        <span className="whitespace-nowrap font-medium tabular-nums text-text-primary">
          {`${row.failureCount} lần`}
        </span>
      ),
    },
    {
      key: "lastFailedAt",
      header: "Lần lỗi cuối",
      width: "minmax(175px, 0.85fr)",
      render: (row) => (
        <span className="text-caption tabular-nums text-text-secondary">
          {vietnamTime(row.lastFailedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "Thao tác",
      stackPlain: true,
      width: "minmax(310px, 1.6fr)",
      align: "right",
      render: (row) => {
        const actions = getDeadLetterAvailableActions(
          row,
          roleMode,
          viewerUserId
        )
        return (
          <div className="space-y-2 xl:text-right">
            {actions.statusHint ? (
              <p className="text-caption text-text-secondary">
                {actions.statusHint}
              </p>
            ) : null}
            <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap xl:justify-end">
              {actions.canReplay ? (
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => onSelectAction(row, "replay")}
                  className="w-full sm:w-auto"
                >
                  <span>{actions.replayLabel}</span>
                </Button>
              ) : null}
              {actions.canPark ? (
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => onSelectAction(row, "park")}
                  className="w-full sm:w-auto"
                >
                  <span>Cất đi</span>
                </Button>
              ) : null}
              {actions.canApprove ? (
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => onSelectAction(row, "approve")}
                  className="w-full sm:w-auto"
                >
                  <span>Duyệt gửi lại</span>
                </Button>
              ) : null}
              {actions.canReject ? (
                <Button
                  type="button"
                  variant="destructive"
                  onClick={() => onSelectAction(row, "reject")}
                  className="w-full sm:w-auto"
                >
                  <span>Từ chối</span>
                </Button>
              ) : null}
              <Button
                type="button"
                variant="ghost"
                onClick={() => onSelectDetail(row)}
                className="w-full sm:w-auto"
              >
                <span>Chi tiết</span>
              </Button>
            </div>
          </div>
        )
      },
    },
  ]
}
