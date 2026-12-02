import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  downloadOrganizationReviewDocument,
  type OrgReview,
} from "../api/organizations"
import {
  useApproveOrgReview,
  useProposeOrgReview,
  useRecheckReviewTaxCode,
} from "../hooks/use-organizations"
import { getOrgReviewActions } from "../lib/org-available-actions"
import {
  ANOMALY_SIGNAL_LABEL,
  reviewKindLabel,
  reviewStageMeta,
  taxMethodLabel,
  taxStatusMeta,
} from "../lib/org-presentation"
import { OperatorOrgManualTaxForm } from "./operator-org-manual-tax-form"

interface OperatorOrgReviewCardProps {
  review: OrgReview
  currentUserId: string | undefined
}

export function OperatorOrgReviewCard({
  review,
  currentUserId,
}: OperatorOrgReviewCardProps) {
  const toast = useToast()
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const [note, setNote] = useState("")
  const [manualOpen, setManualOpen] = useState(false)

  const proposeMutation = useProposeOrgReview()
  const approveMutation = useApproveOrgReview()
  const recheckTaxMutation = useRecheckReviewTaxCode()

  const stage = reviewStageMeta(review.stage)
  const actions = getOrgReviewActions(review, currentUserId)
  const taxMeta = review.taxVerification
    ? taxStatusMeta(review.taxVerification.taxStatus)
    : null
  const hasTitle = Boolean(review.taxVerification?.legalName)
  const showFooter =
    actions.canPropose || actions.canApprove || actions.blockedSameOperator

  async function handleRecheckTax() {
    try {
      const result = await recheckTaxMutation.mutateAsync(review.reviewId)
      toast.add({
        title: `Đã tra lại MST ${result.taxCode}: ${taxStatusMeta(result.taxStatus).label}`,
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleDownload(documentId: string) {
    setDownloadingId(documentId)
    try {
      const blob = await downloadOrganizationReviewDocument(
        review.reviewId,
        documentId
      )
      const url = URL.createObjectURL(blob)
      window.open(url, "_blank", "noopener,noreferrer")
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    } finally {
      setDownloadingId(null)
    }
  }

  async function handlePropose(outcome: "APPROVE" | "REJECT") {
    const customNote = note.trim()
    try {
      await proposeMutation.mutateAsync({
        reviewId: review.reviewId,
        proposal: {
          outcome,
          checks: [
            {
              subject: "LEGAL_ENTITY",
              source: "Đối chiếu sổ thuế quốc gia & hồ sơ tải lên",
              result: outcome === "APPROVE" ? "MATCH" : "MISMATCH",
              checkedAt: new Date().toISOString(),
            },
          ],
          requestedDocuments: [],
          reason:
            customNote ||
            (outcome === "APPROVE"
              ? "Hồ sơ khớp thông tin pháp nhân và đại diện."
              : "Thông tin pháp lý không khớp hồ sơ."),
        },
      })
      setNote("")
      toast.add({
        title: "Đã ghi nhận đề xuất bước 1 — chờ vận hành viên thứ 2 phê duyệt",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleApprove(decision: "APPROVE" | "REJECT_PROPOSAL") {
    try {
      await approveMutation.mutateAsync({ reviewId: review.reviewId, decision })
      toast.add({
        title:
          decision === "APPROVE"
            ? "Đã phê duyệt bước 2 hoàn tất hồ sơ"
            : "Đã trả hồ sơ về bước 1",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <article className="overflow-hidden rounded-lg border border-border bg-surface">
      <div className="flex flex-wrap items-start justify-between gap-4 border-b border-border-soft px-5 py-4">
        <div className="min-w-0 space-y-1">
          <h3 className="text-h3 font-bold text-text-primary">
            {review.taxVerification?.legalName ??
              `${reviewKindLabel(review.kind)} — MST ${review.taxCode}`}
          </h3>
          <p className="text-caption text-text-secondary">
            {[
              reviewKindLabel(review.kind),
              hasTitle ? `MST ${review.taxCode}` : null,
              review.taxVerification?.address ?? null,
            ]
              .filter(Boolean)
              .join(" · ")}
          </p>
        </div>
        <div className="flex shrink-0 flex-col items-end gap-1">
          <StatusBadge variant={stage.variant}>{stage.label}</StatusBadge>
          <span className="text-caption text-text-muted">
            {`Gửi lúc ${vietnamTime(review.createdAt).replace(" (giờ Việt Nam)", "")}`}
          </span>
        </div>
      </div>

      <div className="divide-y divide-border-soft px-5">
        {review.anomalySignals.length > 0 ? (
          <div className="py-3.5">
            <Banner variant="warning">
              {`Tín hiệu cần kiểm tra kỹ: ${review.anomalySignals
                .map((s) => ANOMALY_SIGNAL_LABEL[s])
                .join(" · ")}`}
            </Banner>
          </div>
        ) : null}

        <div className="space-y-3 py-3.5">
          <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-caption font-semibold text-text-primary">
                  Đối chiếu mã số thuế
                </span>
                {taxMeta ? (
                  <StatusBadge variant={taxMeta.variant}>
                    {taxMeta.label}
                  </StatusBadge>
                ) : (
                  <StatusBadge variant="warning">
                    Chưa có kết quả tra cứu
                  </StatusBadge>
                )}
              </div>
              {review.taxVerification ? (
                <p className="truncate text-caption text-text-secondary">
                  {[
                    taxMethodLabel(review.taxVerification.method),
                    review.taxVerification.source,
                    vietnamTime(review.taxVerification.checkedAt).replace(
                      " (giờ Việt Nam)",
                      ""
                    ),
                    review.taxVerification.lookupReference
                      ? `Mã: ${review.taxVerification.lookupReference}`
                      : null,
                  ]
                    .filter(Boolean)
                    .join(" · ")}
                </p>
              ) : (
                <p className="text-caption text-text-muted">
                  Cần tra lại sổ thuế hoặc ghi nhận kết quả tra tay trên cổng Cục Thuế trước khi duyệt.
                </p>
              )}
            </div>

            {review.stage !== "APPROVED" && review.stage !== "REJECTED" ? (
              <div className="flex shrink-0 flex-wrap items-center gap-2">
                <Button
                  type="button"
                  variant="outline"
                  disabled={recheckTaxMutation.isPending}
                  onClick={() => void handleRecheckTax()}
                >
                  <span className="ms text-base">refresh</span>
                  <span>Tra lại MST</span>
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setManualOpen((open) => !open)}
                >
                  <span>
                    {manualOpen ? "Đóng form tra tay" : "Ghi kết quả tra tay"}
                  </span>
                </Button>
              </div>
            ) : null}
          </div>

          {manualOpen ? (
            <OperatorOrgManualTaxForm
              review={review}
              onClose={() => setManualOpen(false)}
            />
          ) : null}
        </div>

        <div className="grid gap-4 py-3.5 md:grid-cols-[auto_minmax(0,1fr)] md:items-start">
          <div className="space-y-1.5">
            <div className="text-caption font-semibold text-text-primary">
              {`Hồ sơ đính kèm (${review.documentIds.length})`}
            </div>
            {review.documentIds.length === 0 ? (
              <p className="text-caption text-text-muted">Không có tài liệu.</p>
            ) : (
              <div className="flex flex-wrap gap-2">
                {review.documentIds.map((docId, idx) => (
                  <Button
                    key={docId}
                    type="button"
                    variant="outline"
                    disabled={downloadingId === docId}
                    onClick={() => void handleDownload(docId)}
                  >
                    <span className="ms text-base">description</span>
                    <span>
                      {downloadingId === docId
                        ? "Đang mở…"
                        : `Xem tài liệu #${idx + 1}`}
                    </span>
                  </Button>
                ))}
              </div>
            )}
          </div>

          <div className="min-w-0">
            {actions.canPropose ? (
              <TextInput
                id={`review-note-${review.reviewId}`}
                label="Ghi chú đối chiếu bước 1 (tuỳ chọn)"
                placeholder="VD: Đã đối chiếu ĐKKD và chữ ký đại diện pháp luật"
                value={note}
                onChange={(event) => setNote(event.target.value)}
              />
            ) : review.proposal ? (
              <div className="space-y-1">
                <div className="text-caption font-semibold text-text-primary">
                  {review.proposal.outcome === "APPROVE"
                    ? "Đề xuất bước 1: Chấp thuận"
                    : "Đề xuất bước 1: Từ chối"}
                </div>
                {review.proposal.reason ? (
                  <p className="text-caption text-text-secondary">
                    {review.proposal.reason}
                  </p>
                ) : null}
              </div>
            ) : (
              <div className="space-y-1">
                <div className="text-caption font-semibold text-text-primary">
                  Tiến độ kiểm duyệt 2 bước
                </div>
                <p className="text-caption text-text-muted">
                  Đang chờ vận hành viên xử lý bước tiếp theo.
                </p>
              </div>
            )}
          </div>
        </div>
      </div>

      {showFooter ? (
        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-border-soft bg-surface-subtle px-5 py-3.5">
          <p className="text-caption text-text-secondary">
            {actions.blockedSameOperator
              ? "Bạn là người đề xuất bước 1 — cần vận hành viên khác phê duyệt bước 2."
              : actions.canPropose
                ? "Đề xuất sẽ chuyển sang vận hành viên thứ 2 kiểm tra độc lập."
                : "Kiểm tra tài liệu và đề xuất bước 1 trước khi phê duyệt."}
          </p>
          <div className="flex flex-wrap gap-2">
            {actions.canPropose ? (
              <>
                <Button
                  type="button"
                  variant="destructive"
                  disabled={proposeMutation.isPending}
                  onClick={() => void handlePropose("REJECT")}
                >
                  <span>Đề xuất từ chối</span>
                </Button>
                <Button
                  type="button"
                  disabled={proposeMutation.isPending}
                  onClick={() => void handlePropose("APPROVE")}
                >
                  <span>Đề xuất duyệt (Bước 1)</span>
                </Button>
              </>
            ) : null}
            {actions.canApprove ? (
              <>
                <Button
                  type="button"
                  variant="outline"
                  disabled={approveMutation.isPending}
                  onClick={() => void handleApprove("REJECT_PROPOSAL")}
                >
                  <span>Trả về bước 1</span>
                </Button>
                <Button
                  type="button"
                  disabled={approveMutation.isPending}
                  onClick={() => void handleApprove("APPROVE")}
                >
                  <span>Phê duyệt đề xuất (Bước 2)</span>
                </Button>
              </>
            ) : null}
          </div>
        </div>
      ) : null}
    </article>
  )
}
