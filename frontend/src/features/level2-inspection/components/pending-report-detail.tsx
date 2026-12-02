import { useRef, useState } from "react"
import {
  defaultSettlementResultDraft,
  InspectionSettlementResultFields,
  validateSettlementResultDraft,
  type SettlementResultDraft,
} from "@/features/inspections"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { useToast } from "@/shared/ui/toast"
import type {
  ExternalVerificationStatus,
  Level2Commission,
  Level2PendingReport,
} from "../api/level2-intake"
import { useReviewLevel2Report } from "../hooks/use-level2-intake"
import { isLevel2ConflictError, level2ErrorMessage } from "../lib/errors"
import { EXTERNAL_VERIFICATION_OPTIONS } from "../lib/level2-status"
import { PendingReportRejectModal } from "./pending-report-reject-modal"
import { SpfDkimBadge } from "./spf-dkim-badge"

export function PendingReportDetail({
  report,
  allCommissions,
  selectableCommissions,
}: {
  report: Level2PendingReport
  allCommissions: Level2Commission[]
  selectableCommissions: Level2Commission[]
}) {
  const toast = useToast()
  const reviewMut = useReviewLevel2Report()

  const autoMatched = report.commissionId !== null
  const [chosenCommissionId, setChosenCommissionId] = useState(
    report.commissionId ?? ""
  )
  const [draft, setDraft] = useState<SettlementResultDraft>(() =>
    defaultSettlementResultDraft()
  )
  const [externalVerification, setExternalVerification] = useState<
    "" | ExternalVerificationStatus
  >("")
  const [error, setError] = useState("")
  const [rejectOpen, setRejectOpen] = useState(false)
  const approveKeyRef = useRef<string | undefined>(undefined)
  const rejectKeyRef = useRef<string | undefined>(undefined)

  const matchedCommission = allCommissions.find(
    (c) => c.commissionId === (report.commissionId ?? chosenCommissionId)
  )

  async function handleApprove(event: React.FormEvent) {
    event.preventDefault()
    setError("")
    const targetCommissionId = report.commissionId ?? chosenCommissionId
    if (!targetCommissionId) {
      setError("Vui lòng chọn hồ sơ yêu cầu giám định cho báo cáo này.")
      return
    }
    const validated = validateSettlementResultDraft(draft)
    if (!validated.ok) {
      setError(validated.error)
      return
    }
    if (!approveKeyRef.current) approveKeyRef.current = newIdempotencyKey()
    try {
      await reviewMut.mutateAsync({
        reportId: report.reportId,
        input: {
          decision: "APPROVE",
          commissionId: targetCommissionId,
          normalizedResult: validated.value,
          ...(externalVerification
            ? { externalVerificationStatus: externalVerification }
            : {}),
        },
        idempotencyKey: approveKeyRef.current,
      })
      approveKeyRef.current = undefined
      toast.add({
        title: "Đã duyệt báo cáo giám định cấp 2",
        type: "success",
      })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) approveKeyRef.current = undefined
      setError(
        isLevel2ConflictError(failure)
          ? "Báo cáo hoặc hồ sơ đã thay đổi, tải lại"
          : level2ErrorMessage(failure)
      )
    }
  }

  async function handleReject() {
    setError("")
    const targetCommissionId = report.commissionId ?? chosenCommissionId
    if (!targetCommissionId) {
      setError("Cần chọn hồ sơ liên quan trước khi từ chối báo cáo.")
      setRejectOpen(false)
      return
    }
    if (!rejectKeyRef.current) rejectKeyRef.current = newIdempotencyKey()
    try {
      await reviewMut.mutateAsync({
        reportId: report.reportId,
        input: { decision: "REJECT", commissionId: targetCommissionId },
        idempotencyKey: rejectKeyRef.current,
      })
      rejectKeyRef.current = undefined
      setRejectOpen(false)
      toast.add({ title: "Đã từ chối báo cáo giám định", type: "success" })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) rejectKeyRef.current = undefined
      setRejectOpen(false)
      setError(
        isLevel2ConflictError(failure)
          ? "Báo cáo hoặc hồ sơ đã thay đổi, tải lại"
          : level2ErrorMessage(failure)
      )
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <h3 className="text-lg font-medium">{report.subject || "Báo cáo cấp 2"}</h3>
          <p className="text-xs text-text-secondary">
            Từ <span className="font-mono">{report.senderDomain}</span> ·{" "}
            {vietnamTime(report.receivedAt)}
          </p>
        </div>
        <SpfDkimBadge result={report.spfDkimResult} />
      </div>

      <KeyValueList
        items={[
          {
            label: "Mã tệp (fileId)",
            stackOnNarrow: true,
            value: <span className="font-mono text-xs">{report.fileId}</span>,
          },
          {
            label: "SHA-256 tệp báo cáo (reportFileHash)",
            stackOnNarrow: true,
            value: (
              <span className="font-mono text-xs break-all">
                {report.reportFileHash}
              </span>
            ),
          },
          {
            label: "Hồ sơ khớp tự động",
            value: autoMatched
              ? `${matchedCommission?.org ?? ""} (${report.commissionId})`
              : "Chưa khớp hồ sơ",
          },
          ...(report.contractId
            ? [
                {
                  label: "Hợp đồng / Đợt",
                  value: (
                    <span className="font-mono text-xs">
                      {report.contractId} / {report.milestoneId ?? "—"}
                    </span>
                  ),
                },
              ]
            : []),
        ]}
      />

      <Banner variant="info">
        Contract hiện hành chưa mở đường dẫn tải trực tiếp tệp đính kèm theo{" "}
        <span className="font-mono">fileId</span>; đối chiếu{" "}
        <span className="font-mono">reportFileHash</span> với bản gốc trong hòm
        thư trước khi duyệt.
      </Banner>

      {autoMatched ? (
        <div className="rounded-sm border border-border bg-page-bg px-3 py-2 text-xs text-text-secondary">
          Báo cáo đã tự khớp hồ sơ{" "}
          <span className="font-mono text-text-primary">
            {report.commissionId}
          </span>
          ; không thể đổi sang hồ sơ khác.
        </div>
      ) : (
        <SelectDropdown
          id="l2-pending-commission"
          label="Chọn hồ sơ yêu cầu giám định"
          required
          disabled={reviewMut.isPending}
          value={chosenCommissionId || null}
          placeholder="Chọn commission..."
          options={selectableCommissions.map((c) => ({
            value: c.commissionId,
            label: `${c.org} · HĐ ${c.contractId.slice(0, 8)} · ${c.caseId ?? c.status}`,
          }))}
          onChange={(val) => setChosenCommissionId(val ?? "")}
        />
      )}

      <form
        className="space-y-4 border-t border-border pt-4"
        onSubmit={(event) => void handleApprove(event)}
      >
        <h4 className="text-sm font-medium text-text-primary">
          Kết quả chuẩn hoá từ báo cáo
        </h4>
        <InspectionSettlementResultFields
          idPrefix={`l2-review-${report.reportId.slice(0, 8)}`}
          draft={draft}
          onChange={setDraft}
          disabled={reviewMut.isPending}
        />

        <SelectDropdown
          id={`l2-ext-verify-${report.reportId.slice(0, 8)}`}
          label="Trạng thái kiểm tra trên cổng tổ chức (không bắt buộc)"
          disabled={reviewMut.isPending}
          value={externalVerification}
          options={EXTERNAL_VERIFICATION_OPTIONS.map((opt) => ({
            value: opt.value,
            label: opt.label,
          }))}
          onChange={(val) =>
            setExternalVerification(
              (val ?? "") as "" | ExternalVerificationStatus
            )
          }
        />

        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}

        <div className="flex flex-wrap gap-3">
          <Button type="submit" disabled={reviewMut.isPending}>
            {reviewMut.isPending ? "Đang duyệt…" : "Duyệt báo cáo"}
          </Button>
          <Button
            type="button"
            variant="outline"
            disabled={reviewMut.isPending}
            onClick={() => setRejectOpen(true)}
          >
            Từ chối báo cáo
          </Button>
        </div>
      </form>

      <PendingReportRejectModal
        open={rejectOpen}
        pending={reviewMut.isPending}
        onOpenChange={setRejectOpen}
        onConfirm={() => void handleReject()}
      />
    </div>
  )
}
