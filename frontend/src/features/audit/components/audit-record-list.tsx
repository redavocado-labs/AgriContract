import { useState } from "react"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { EmptyState } from "@/shared/ui/empty-state"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { AdminAuditRecord } from "../api/audit"
import {
  formatAuditEventLabel,
  formatSubjectLabel,
  isUnreadableAuditRecord,
  truncateAuditHash,
} from "../lib/event-labels"
import {
  AuditRecordDetailModal,
  type AnyAuditRecord,
} from "./audit-record-detail-modal"

function isAdminRecord(record: AnyAuditRecord): record is AdminAuditRecord {
  return "globalSeq" in record
}

function shortAuditTime(value?: string | null): string {
  if (!value) return "—"
  return vietnamTime(value).replace(" (giờ Việt Nam)", "")
}

function HashCell({ hash }: { hash: string | null }) {
  if (!hash) return <span className="text-xs text-text-muted">—</span>
  return (
    <span
      className="font-mono text-xs text-text-primary"
      title={hash}
      onClick={(e) => e.stopPropagation()}
    >
      <ContentHashDisplay hash={hash} className="text-xs" />
    </span>
  )
}

export function AuditRecordList({
  records,
  mode,
  brokenRecordId,
  indexOffset,
  onSelectContract,
}: {
  records: readonly AnyAuditRecord[]
  mode: "party" | "admin-contract" | "admin-global"
  brokenRecordId?: string | null
  /** For contract trails (total down to 1); admin-global uses globalSeq directly. */
  indexOffset?: number
  onSelectContract?: (contractId: string) => void
}) {
  const [selected, setSelected] = useState<AnyAuditRecord | null>(null)
  const isAdmin = mode !== "party"
  const isGlobal = mode === "admin-global"
  const total = indexOffset ?? records.length

  if (!records.length) {
    return (
      <EmptyState
        icon="history"
        title="Chưa có bản ghi bằng chứng"
        description="Nhật ký sẽ xuất hiện khi phát sinh sự kiện cần lưu vết."
      />
    )
  }

  return (
    <>
      <div className="hidden overflow-x-auto rounded-md border-[0.5px] border-border bg-surface md:block">
        <table className="w-full border-collapse text-left text-sm">
          <thead>
            <tr className="bg-surface-muted text-caption font-medium text-text-secondary">
              <th className="px-3 py-2.5">{isGlobal ? "Seq" : "#"}</th>
              {mode === "admin-contract" && <th className="px-3 py-2.5">Seq</th>}
              <th className="px-3 py-2.5">Thời điểm (VN)</th>
              {isGlobal && <th className="px-3 py-2.5">Chủ thể</th>}
              <th className="px-3 py-2.5">Sự kiện</th>
              <th className="px-3 py-2.5">Mã</th>
              {isAdmin && <th className="px-3 py-2.5">Nối cùng chủ thể</th>}
              {isAdmin && <th className="px-3 py-2.5">Nối toàn hệ thống</th>}
            </tr>
          </thead>
          <tbody>
            {records.map((row, idx) => {
              const adminRow = isAdminRecord(row) ? row : null
              const unreadable = adminRow ? isUnreadableAuditRecord(adminRow) : false
              const broken = Boolean(brokenRecordId && row.recordId === brokenRecordId)
              const orderLabel = isGlobal ? adminRow?.globalSeq : total - idx
              return (
                <tr
                  key={row.recordId}
                  onClick={() => setSelected(row)}
                  className={cn(
                    "cursor-pointer border-t-[0.5px] border-border transition-colors hover:bg-surface-muted/60",
                    broken && "bg-danger-tint/70 text-danger",
                    unreadable && !broken && "bg-danger-tint/40 text-danger"
                  )}
                >
                  <td className="px-3 py-3 font-mono text-xs whitespace-nowrap">
                    {orderLabel}
                  </td>
                  {mode === "admin-contract" && (
                    <td className="px-3 py-3 font-mono text-xs whitespace-nowrap">
                      {adminRow?.globalSeq}
                    </td>
                  )}
                  <td className="px-3 py-3 text-xs whitespace-nowrap text-text-secondary">
                    {shortAuditTime(row.createdAt)}
                  </td>
                  {isGlobal && adminRow && (
                    <td
                      className="px-3 py-3 text-xs whitespace-nowrap"
                      onClick={(e) => e.stopPropagation()}
                    >
                      {adminRow.subjectType === "CONTRACT" &&
                      adminRow.subjectId &&
                      onSelectContract ? (
                        <button
                          type="button"
                          className="font-medium text-primary underline hover:text-primary/80"
                          onClick={() => onSelectContract(adminRow.subjectId!)}
                        >
                          {formatSubjectLabel(adminRow.subjectType, adminRow.subjectId)}
                        </button>
                      ) : (
                        formatSubjectLabel(adminRow.subjectType, adminRow.subjectId)
                      )}
                    </td>
                  )}
                  <td className="px-3 py-3">
                    {unreadable ? (
                      <span className="font-medium text-danger">
                        Bản ghi không đọc được
                      </span>
                    ) : (
                      <span className={cn(broken && "font-medium text-danger")}>
                        {formatAuditEventLabel(row)}
                      </span>
                    )}
                  </td>
                  <td className="px-3 py-3 whitespace-nowrap">
                    <HashCell hash={row.recordHash} />
                  </td>
                  {isAdmin && adminRow && (
                    <>
                      <td className="px-3 py-3 whitespace-nowrap">
                        <HashCell hash={adminRow.prevHashSubject} />
                      </td>
                      <td className="px-3 py-3 whitespace-nowrap">
                        <HashCell hash={adminRow.prevHashGlobal} />
                      </td>
                    </>
                  )}
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      <div className="space-y-3 md:hidden">
        {records.map((row, idx) => {
          const adminRow = isAdminRecord(row) ? row : null
          const unreadable = adminRow ? isUnreadableAuditRecord(adminRow) : false
          const broken = Boolean(brokenRecordId && row.recordId === brokenRecordId)
          const orderLabel = isGlobal ? adminRow?.globalSeq : total - idx
          return (
            <button
              key={row.recordId}
              type="button"
              onClick={() => setSelected(row)}
              className={cn(
                "w-full space-y-2 rounded-md border border-border bg-surface p-4 text-left",
                broken && "border-danger bg-danger-tint/60",
                unreadable && !broken && "border-danger/60 bg-danger-tint/30"
              )}
            >
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-text-secondary">
                <span className="font-mono">
                  #{orderLabel}
                  {mode === "admin-contract" && adminRow
                    ? ` · global #${adminRow.globalSeq}`
                    : ""}
                </span>
                <span>{row.createdAt ? vietnamTime(row.createdAt) : "—"}</span>
              </div>
              {isGlobal && adminRow && (
                <div className="text-xs text-text-secondary">
                  {formatSubjectLabel(adminRow.subjectType, adminRow.subjectId)}
                </div>
              )}
              <div
                className={cn(
                  "text-sm font-medium",
                  (broken || unreadable) && "text-danger"
                )}
              >
                {unreadable
                  ? "Bản ghi không đọc được"
                  : formatAuditEventLabel(row)}
              </div>
              <div className="font-mono text-xs text-text-secondary break-all">
                Mã: {truncateAuditHash(row.recordHash)}
              </div>
              {isAdmin && adminRow && (
                <div className="space-y-0.5 font-mono text-micro text-text-muted break-all">
                  <div>
                    Nối chủ thể:{" "}
                    {adminRow.prevHashSubject
                      ? truncateAuditHash(adminRow.prevHashSubject)
                      : "—"}
                  </div>
                  <div>
                    Nối hệ thống:{" "}
                    {adminRow.prevHashGlobal
                      ? truncateAuditHash(adminRow.prevHashGlobal)
                      : "—"}
                  </div>
                </div>
              )}
            </button>
          )
        })}
      </div>

      <AuditRecordDetailModal
        record={selected}
        adminMode={isAdmin}
        onClose={() => setSelected(null)}
      />
    </>
  )
}
