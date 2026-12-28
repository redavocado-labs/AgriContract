import { useState } from "react"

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
} from "../hooks/use-organizations"
import {
  getOrgReviewActions,
  hasOrganizationReviewSourceMismatch,
} from "../lib/org-available-actions"
import {
  ANOMALY_SIGNAL_LABEL,
  organizationError,
  reviewKindLabel,
  reviewStageMeta,
} from "../lib/org-presentation"
import { OperatorOrgReviewFooter } from "./operator-org-review-footer"
import { OperatorOrgTaxRow } from "./operator-org-tax-row"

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
  const [overrideReason, setOverrideReason] = useState("")

  const proposeMutation = useProposeOrgReview()
  const approveMutation = useApproveOrgReview()

  const stage = reviewStageMeta(review.stage)
  const actions = getOrgReviewActions(review, currentUserId)
  const hasSourceMismatch = hasOrganizationReviewSourceMismatch(review)
  const hasTitle = Boolean(review.taxVerification?.legalName)
  const showFooter =
    actions.canPropose || actions.canApprove || actions.blockedSameOperator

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
      toast.add({ title: organizationError(err), type: "error" })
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
      toast.add({ title: organizationError(err), type: "error" })
    }
  }

  async function handleApprove(approve: boolean) {
    if (approve && hasSourceMismatch && !overrideReason.trim()) return
    try {
      await approveMutation.mutateAsync({
        reviewId: review.reviewId,
        approve,
        note: note.trim() || null,
        overrideReason:
          approve && hasSourceMismatch ? overrideReason.trim() : null,
      })
      setNote("")
      setOverrideReason("")
      toast.add({
        title: approve
          ? "Đã phê duyệt bước 2 hoàn tất hồ sơ"
          : "Đã trả hồ sơ về bước 1",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: organizationError(err), type: "error" })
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
        <div className="flex shrink-0 flex-col items-start gap-1 sm:items-end">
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

        <OperatorOrgTaxRow review={review} />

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
                        : `Xem tài liệu ${idx + 1}`}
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
              <div className="space-y-3">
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
                {actions.canApprove ? (
                  <div className="space-y-3">
                    <TextInput
                      id={`review-approval-note-${review.reviewId}`}
                      label="Ghi chú bước 2 (tuỳ chọn)"
                      maxLength={1000}
                      placeholder="Ghi chú kiểm tra độc lập bước 2"
                      value={note}
                      onChange={(event) => setNote(event.target.value)}
                    />
                    {hasSourceMismatch ? (
                      <TextInput
                        id={`review-override-reason-${review.reviewId}`}
                        label="Lý do duyệt dù dữ liệu nguồn không khớp"
                        required
                        maxLength={1000}
                        placeholder="Ghi rõ căn cứ đối chiếu hồ sơ gốc khi chấp thuận dù dữ liệu nguồn lệch"
                        value={overrideReason}
                        onChange={(event) =>
                          setOverrideReason(event.target.value)
                        }
                      />
                    ) : null}
                  </div>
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
        <OperatorOrgReviewFooter
          actions={actions}
          proposePending={proposeMutation.isPending}
          approvePending={approveMutation.isPending}
          approveDisabled={hasSourceMismatch && !overrideReason.trim()}
          onPropose={(outcome) => void handlePropose(outcome)}
          onApprove={(approve) => void handleApprove(approve)}
        />
      ) : null}
    </article>
  )
}
