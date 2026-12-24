import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { DataTableColumn } from "@/shared/ui/data-table"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { SystemLockHistoryEntry } from "../api/system-lock"

export const systemLockHistoryColumns: DataTableColumn<SystemLockHistoryEntry>[] =
  [
    {
      key: "action",
      header: "Hành động",
      width: "minmax(7rem, 0.7fr)",
      render: (entry) => (
        <StatusBadge
          variant={entry.action === "LOCKED" ? "danger" : "success"}
        >
          {entry.action === "LOCKED" ? "Khoá" : "Mở khoá"}
        </StatusBadge>
      ),
    },
    {
      key: "occurredAt",
      header: "Thời điểm",
      width: "minmax(12rem, 1.1fr)",
      render: (entry) => (
        <span className="whitespace-nowrap text-body-sm text-text-primary">
          {vietnamTime(entry.occurredAt)}
        </span>
      ),
    },
    {
      key: "reason",
      header: "Lý do",
      width: "minmax(16rem, 2fr)",
      render: (entry) => (
        <span className="break-words text-body-sm text-text-primary">
          {entry.reason}
        </span>
      ),
    },
    {
      key: "verifierOrgId",
      header: "Đơn vị xác minh",
      width: "minmax(11rem, 1.1fr)",
      render: (entry) => (
        <span className="font-mono text-caption text-text-secondary">
          {entry.verifierOrgId}
        </span>
      ),
    },
  ]
