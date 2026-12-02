import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { AdminAuditRecord, PartyAuditRecord } from "../api/audit"
import {
  formatAuditEventLabel,
  formatSubjectLabel,
  isUnreadableAuditRecord,
} from "../lib/event-labels"

export type AnyAuditRecord = PartyAuditRecord | AdminAuditRecord

function isAdminRecord(record: AnyAuditRecord): record is AdminAuditRecord {
  return "globalSeq" in record
}

function formatContentValue(value: unknown): string {
  if (value === null) return "null"
  if (value === undefined) return "—"
  if (typeof value === "string" || typeof value === "number" || typeof value === "boolean")
    return String(value)
  return JSON.stringify(value)
}

export function AuditRecordDetailModal({
  record,
  adminMode,
  onClose,
}: {
  record: AnyAuditRecord | null
  adminMode: boolean
  onClose: () => void
}) {
  if (!record) return null
  const unreadable = isAdminRecord(record) && isUnreadableAuditRecord(record)
  const contentEntries = record.content ? Object.entries(record.content) : []

  const items = [
    {
      label: "Sự kiện",
      value: unreadable ? (
        <span className="font-medium text-danger">Bản ghi không đọc được</span>
      ) : (
        formatAuditEventLabel(record)
      ),
    },
    {
      label: "Loại nguồn",
      value: (
        <span className="font-mono text-xs break-all">
          {record.sourceType ?? "—"} / {record.sourceEventType ?? "—"}
        </span>
      ),
    },
    {
      label: "Thời điểm",
      value: record.createdAt ? vietnamTime(record.createdAt) : "Không đọc được",
    },
    {
      label: "Mã bản ghi (recordHash)",
      value: (
        <ContentHashDisplay
          hash={record.recordHash}
          truncate={false}
          className="text-xs break-all"
        />
      ),
    },
    ...(adminMode && isAdminRecord(record)
      ? [
          {
            label: "Thứ tự toàn hệ thống (globalSeq)",
            value: <span className="font-mono">#{record.globalSeq}</span>,
          },
          {
            label: "Chủ thể",
            value: (
              <span className="break-all">
                {formatSubjectLabel(record.subjectType, record.subjectId)}{" "}
                {record.subjectId && (
                  <span className="font-mono text-xs text-text-secondary">
                    ({record.subjectId})
                  </span>
                )}
              </span>
            ),
          },
          {
            label: "Mã sự kiện nguồn (sourceEventId)",
            value: (
              <span className="font-mono text-xs break-all">
                {record.sourceEventId ?? "—"}
              </span>
            ),
          },
          {
            label: "Nối cùng chủ thể (prevHashSubject)",
            value: record.prevHashSubject ? (
              <ContentHashDisplay
                hash={record.prevHashSubject}
                truncate={false}
                className="text-xs break-all"
              />
            ) : (
              "Bản ghi đầu tiên của chủ thể"
            ),
          },
          {
            label: "Nối toàn hệ thống (prevHashGlobal)",
            value: record.prevHashGlobal ? (
              <ContentHashDisplay
                hash={record.prevHashGlobal}
                truncate={false}
                className="text-xs break-all"
              />
            ) : (
              "Bản ghi đầu tiên của hệ thống"
            ),
          },
        ]
      : []),
  ]

  return (
    <Modal
      open={Boolean(record)}
      onOpenChange={(open) => !open && onClose()}
      size="lg"
      title="Chi tiết bản ghi bằng chứng"
    >
      <div className="max-h-[70vh] space-y-4 overflow-y-auto pr-1">
        <KeyValueList items={items} />
        <div className="space-y-2">
          <h3 className="text-sm font-medium text-text-primary">
            Nội dung lưu trong chuỗi
          </h3>
          {contentEntries.length ? (
            <KeyValueList
              items={contentEntries.map(([key, val]) => ({
                label: key,
                value: (
                  <span className="font-mono text-xs break-all">
                    {formatContentValue(val)}
                  </span>
                ),
              }))}
            />
          ) : (
            <p className="text-sm text-text-secondary">
              {unreadable
                ? "Không đọc được nội dung bản ghi."
                : "Không có dữ liệu chi tiết."}
            </p>
          )}
        </div>
      </div>
    </Modal>
  )
}
