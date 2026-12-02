import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Tooltip } from "@/shared/ui/tooltip"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import {
  auditError,
  type AnchorStatus,
  type AuditChainVerification,
} from "../api/audit"
import { brokenReasonMessage } from "../lib/event-labels"

export function AuditChainSummary({
  currentRecordHash,
  anchorStatus,
  verification,
  verifying,
  verifyError,
  onVerify,
}: {
  currentRecordHash: string
  anchorStatus: AnchorStatus
  verification?: AuditChainVerification
  verifying: boolean
  verifyError?: unknown
  onVerify: () => void
}) {
  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <p className="text-xs text-text-secondary">Mã bằng chứng hiện tại</p>
          <ContentHashDisplay hash={currentRecordHash} className="max-w-full break-all" />
        </div>
        <Button
          variant="outline"
          size="sm"
          disabled={verifying}
          onClick={onVerify}
        >
          {verifying ? "Đang kiểm tra…" : "Kiểm tra lại"}
        </Button>
      </div>

      <div className="grid gap-3 border-t-[0.5px] border-border pt-3 text-sm sm:grid-cols-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-text-secondary">Trạng thái chuỗi:</span>
          {verifying && !verification ? (
            <span className="text-text-secondary">Đang kiểm tra…</span>
          ) : verification?.status === "INTACT" ? (
            <span className="inline-flex flex-wrap items-center gap-1.5 font-medium text-success">
              <span className="ms text-base" aria-hidden="true">
                check_circle
              </span>
              <span>Nguyên vẹn</span>
              <span className="font-normal text-xs text-text-secondary">
                (kiểm lúc {vietnamTime(verification.checkedAt)})
              </span>
            </span>
          ) : verification?.status === "BROKEN" ? (
            <span className="inline-flex items-center gap-1.5 font-medium text-danger">
              <span className="ms text-base" aria-hidden="true">
                cancel
              </span>
              <span>Chuỗi bị hỏng</span>
            </span>
          ) : verifyError ? (
            <span className="text-danger">{auditError(verifyError)}</span>
          ) : (
            <span className="text-text-secondary">Chưa kiểm tra</span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-text-secondary">Đóng dấu thời gian:</span>
          {anchorStatus === "ANCHORED" ? (
            <StatusBadge variant="success">Đã đóng dấu OpenTimestamps</StatusBadge>
          ) : (
            <>
              <span className="text-text-primary">chưa có</span>
              <Tooltip content="Việc xoá các bản ghi mới nhất chỉ phát hiện được sau khi có dấu thời gian độc lập">
                <span
                  aria-label="Giải thích đóng dấu thời gian"
                  className="ms text-base text-text-muted"
                >
                  info
                </span>
              </Tooltip>
            </>
          )}
        </div>
      </div>

      {verification?.status === "BROKEN" && (
        <Banner role="alert" variant="danger">
          <div className="space-y-1">
            <p className="font-medium">
              {brokenReasonMessage(verification.brokenReason)}
            </p>
            {verification.brokenRecordId && (
              <p className="font-mono text-xs break-all">
                Bản ghi hỏng: {verification.brokenRecordId}
              </p>
            )}
          </div>
        </Banner>
      )}
    </section>
  )
}
