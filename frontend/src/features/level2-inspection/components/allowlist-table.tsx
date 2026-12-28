import { vietnamDate } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { RecordCard } from "@/shared/ui/record-card"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Level2Organisation } from "../api/allowlist"
import { lookupSourceMeta } from "../lib/level2-status"

export function AllowlistTable({
  rows,
  onEdit,
  onToggle,
}: {
  rows: Level2Organisation[]
  onEdit: (org: Level2Organisation) => void
  onToggle: (org: Level2Organisation) => void
}) {
  const columns: DataTableColumn<Level2Organisation>[] = [
    {
      key: "name",
      header: "Tên tổ chức",
      width: "1.4fr",
      render: (row) => <span className="font-medium">{row.name}</span>,
    },
    {
      key: "email",
      header: "Email nhận yêu cầu",
      width: "1.4fr",
      render: (row) => (
        <span className="font-mono text-xs">{row.requestEmail ?? "—"}</span>
      ),
    },
    {
      key: "cert",
      header: "Số chứng nhận",
      width: "1fr",
      render: (row) => (
        <span className="font-mono text-xs">{row.certificateNumber ?? "—"}</span>
      ),
    },
    {
      key: "source",
      header: "Nguồn tra cứu",
      width: "1fr",
      render: (row) => {
        if (!row.lookupSource) return "—"
        const meta = lookupSourceMeta(row.lookupSource)
        return (
          <a
            href={meta.url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary underline"
          >
            {meta.label}
          </a>
        )
      },
    },
    {
      key: "status",
      header: "Trạng thái",
      width: "0.9fr",
      render: (row) => (
        <StatusBadge variant={row.active ? "success" : "neutral"}>
          {row.active ? "Đang dùng" : "Ngừng dùng"}
        </StatusBadge>
      ),
    },
    {
      key: "addedAt",
      header: "Ngày thêm",
      width: "1.2fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamDate(row.addedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "Thao tác",
      width: "200px",
      align: "right",
      render: (row) => (
        <div className="flex justify-end gap-2 whitespace-nowrap">
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => onEdit(row)}
          >
            Sửa
          </Button>
          <Button
            type="button"
            size="sm"
            variant={row.active ? "ghost" : "outline"}
            onClick={() => onToggle(row)}
          >
            {row.active ? "Ngừng dùng" : "Dùng lại"}
          </Button>
        </div>
      ),
    },
  ]

  return (
    <>
      <DataTable
        className="hidden xl:block"
        columns={columns}
        rows={rows}
        rowKey={(row) => row.organisationId}
      />
      <div className="space-y-3 xl:hidden">
        {rows.map((row) => {
          const sourceMeta = row.lookupSource
            ? lookupSourceMeta(row.lookupSource)
            : null
          return (
            <div
              key={row.organisationId}
              className="space-y-3 rounded-md border border-border bg-surface p-4"
            >
              <RecordCard
                className="border-0 p-0"
                code={row.name}
                subtitle={row.requestEmail ?? "Chưa có email"}
                badge={
                  <StatusBadge variant={row.active ? "success" : "neutral"}>
                    {row.active ? "Đang dùng" : "Ngừng dùng"}
                  </StatusBadge>
                }
                rows={[
                  {
                    label: "Số chứng nhận",
                    value: row.certificateNumber ?? "—",
                  },
                  {
                    label: "Nguồn tra cứu",
                    value: sourceMeta ? (
                      <a
                        href={sourceMeta.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="text-primary underline"
                      >
                        {sourceMeta.label}
                      </a>
                    ) : (
                      "—"
                    ),
                  },
                  { label: "Ngày thêm", value: vietnamDate(row.addedAt) },
                ]}
              />
              <div className="flex flex-wrap gap-2 border-t border-border pt-3">
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  onClick={() => onEdit(row)}
                >
                  Sửa
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  onClick={() => onToggle(row)}
                >
                  {row.active ? "Ngừng dùng" : "Dùng lại"}
                </Button>
              </div>
            </div>
          )
        })}
      </div>
    </>
  )
}
