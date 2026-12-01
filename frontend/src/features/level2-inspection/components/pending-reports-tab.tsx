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
import { EmptyState } from "@/shared/ui/empty-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { QueueListWithPanel } from "@/shared/ui/queue-list-with-panel"
import { RecordCard } from "@/shared/ui/record-card"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type {
  ExternalVerificationStatus,
  Level2Commission,
  Level2PendingReport,
} from "../api/level2-intake"
import {
  useLevel2Commissions,
  usePendingLevel2Reports,
  useReviewLevel2Report,
} from "../hooks/use-level2-intake"
import { isLevel2ConflictError, level2ErrorMessage } from "../lib/errors"
import {
  EXTERNAL_VERIFICATION_OPTIONS,
  selectableManualCommissions,
} from "../lib/level2-status"
import { SpfDkimBadge } from "./spf-dkim-badge"

export function PendingReportsTab() {
  const reports = usePendingLevel2Reports(true)
  const commissions = useLevel2Commissions(undefined, true)
  const [selectedId, setSelectedId] = useState<string | null>(null)

  if (reports.isPending) return <Skeleton className="h-72" />
  if (reports.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void reports.refetch()}
      >
        {level2ErrorMessage(reports.error)}
      </Banner>
    )

  const items = reports.data ?? []
  if (items.length === 0)
    return (
      <EmptyState
        title="Không có báo cáo Level 2 chờ duyệt"
        description="Khi có email đính kèm báo cáo từ tổ chức giám định, báo cáo sẽ hiện ở đây để đối chiếu và duyệt."
      />
    )

  const active =
    items.find((item) => item.reportId === selectedId) ?? items[0]!
  const selectable = selectableManualCommissions(commissions.data ?? [])

  const detailNode = (
    <PendingReportDetail
      key={active.reportId}
      report={active}
      allCommissions={commissions.data ?? []}
      selectableCommissions={selectable}
    />
  )

  return (
    <div className="space-y-4">
      <QueueListWithPanel
        className="hidden lg:grid"
        items={items.map((item) => ({
          key: item.reportId,
          title: item.subject || "(Không có tiêu đề)",
          subtitle: `${item.senderDomain} · ${vietnamTime(item.receivedAt).replace(" (giờ Việt Nam)", "")}`,
          badge: (
            <div className="mt-1 flex flex-wrap gap-1.5">
              <SpfDkimBadge result={item.spfDkimResult} />
              <StatusBadge variant={item.commissionId ? "success" : "warning"}>
                {item.commissionId ? "Đã khớp hồ sơ" : "Chưa khớp hồ sơ"}
              </StatusBadge>
            </div>
          ),
        }))}
        activeKey={active.reportId}
        onSelect={setSelectedId}
        detail={detailNode}
      />

      <div className="space-y-3 lg:hidden">
        {items.map((item) => (
          <RecordCard
            key={item.reportId}
            code={item.subject || "(Không có tiêu đề)"}
            subtitle={`${item.senderDomain} · ${vietnamTime(item.receivedAt)}`}
            badge={
              <StatusBadge variant={item.commissionId ? "success" : "warning"}>
                {item.commissionId ? "Đã khớp hồ sơ" : "Chưa khớp hồ sơ"}
              </StatusBadge>
            }
            chevron
            onClick={() => setSelectedId(item.reportId)}
          />
        ))}
        <div className="rounded-md border border-border bg-surface p-4">
          {detailNode}
        </div>
      </div>
    </div>
  )
}

function PendingReportDetail({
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

      <Modal
        open={rejectOpen}
        onOpenChange={(open) => !reviewMut.isPending && setRejectOpen(open)}
        size="sm"
        title="Từ chối báo cáo này?"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={reviewMut.isPending}
              onClick={() => setRejectOpen(false)}
            >
              Xem lại
            </Button>
            <Button
              type="button"
              variant="destructive-solid"
              disabled={reviewMut.isPending}
              onClick={() => void handleReject()}
            >
              {reviewMut.isPending ? "Đang từ chối…" : "Xác nhận từ chối"}
            </Button>
          </>
        }
      >
        <p>
          Từ chối là trạng thái cuối cho tệp báo cáo này; hồ sơ giám định vẫn tiếp
          tục chờ báo cáo hợp lệ khác.
        </p>
      </Modal>
    </div>
  )
}
