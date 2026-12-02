import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { SegmentedControl } from "@/shared/ui/segmented-control"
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
  useRecordManualTaxLookup,
} from "../hooks/use-organizations"
import { getOrgReviewActions } from "../lib/org-available-actions"
import {
  ANOMALY_SIGNAL_LABEL,
  reviewKindLabel,
  reviewStageMeta,
  taxMethodLabel,
  taxStatusMeta,
} from "../lib/org-presentation"

interface OperatorOrgReviewsPanelProps {
  reviews: OrgReview[]
}

export function OperatorOrgReviewsPanel({
  reviews,
}: OperatorOrgReviewsPanelProps) {
  const { userId } = useAuthStore()
  const toast = useToast()
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const [notes, setNotes] = useState<Record<string, string>>({})
  const [manualOpenId, setManualOpenId] = useState<string | null>(null)
  const [manualStatus, setManualStatus] = useState<
    "VALID_ACTIVE" | "INVALID" | "INACTIVE"
  >("VALID_ACTIVE")
  const [manualLegalName, setManualLegalName] = useState("")
  const [manualSource, setManualSource] = useState("tracuunnt.gdt.gov.vn")
  const [manualRef, setManualRef] = useState("")

  const proposeMutation = useProposeOrgReview()
  const approveMutation = useApproveOrgReview()
  const recheckTaxMutation = useRecheckReviewTaxCode()
  const manualTaxMutation = useRecordManualTaxLookup()

  function openManualForm(review: OrgReview) {
    if (manualOpenId === review.reviewId) {
      setManualOpenId(null)
      return
    }
    setManualOpenId(review.reviewId)
    setManualStatus("VALID_ACTIVE")
    setManualLegalName(review.taxVerification?.legalName ?? "")
    setManualSource("tracuunnt.gdt.gov.vn")
    setManualRef("")
  }

  async function handleRecheckTax(reviewId: string) {
    try {
      const result = await recheckTaxMutation.mutateAsync(reviewId)
      toast.add({
        title: `Đã tra lại MST ${result.taxCode}: ${taxStatusMeta(result.taxStatus).label}`,
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleSubmitManualTax(
    event: React.FormEvent,
    review: OrgReview
  ) {
    event.preventDefault()
    const legalName = manualLegalName.trim()
    const source = manualSource.trim()
    const lookupReference = manualRef.trim()
    if (!legalName || !source || !lookupReference) {
      toast.add({
        title: "Nhập đủ tên pháp lý, nguồn tra cứu và mã/liên kết tra cứu.",
        type: "error",
      })
      return
    }
    try {
      await manualTaxMutation.mutateAsync({
        reviewId: review.reviewId,
        input: {
          taxStatus: manualStatus,
          legalName,
          address: review.taxVerification?.address ?? null,
          source,
          lookupReference,
          checkedAt: new Date().toISOString(),
        },
      })
      setManualOpenId(null)
      toast.add({
        title: "Đã lưu kết quả tra tay trên cổng chính thức (hiệu lực 30 ngày)",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleDownload(reviewId: string, documentId: string) {
    setDownloadingId(documentId)
    try {
      const blob = await downloadOrganizationReviewDocument(reviewId, documentId)
      const url = URL.createObjectURL(blob)
      window.open(url, "_blank", "noopener,noreferrer")
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    } finally {
      setDownloadingId(null)
    }
  }

  async function handlePropose(
    reviewId: string,
    outcome: "APPROVE" | "REJECT"
  ) {
    const customNote = notes[reviewId]?.trim()
    try {
      await proposeMutation.mutateAsync({
        reviewId,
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
      setNotes((prev) => {
        const next = { ...prev }
        delete next[reviewId]
        return next
      })
      toast.add({
        title: "Đã ghi nhận đề xuất bước 1 — chờ vận hành viên thứ 2 phê duyệt",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleApprove(
    reviewId: string,
    decision: "APPROVE" | "REJECT_PROPOSAL"
  ) {
    try {
      await approveMutation.mutateAsync({ reviewId, decision })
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

  if (reviews.length === 0) {
    return (
      <EmptyState
        icon="task_alt"
        title="Không có hồ sơ tổ chức nào chờ duyệt"
        description="Khi có tổ chức đăng ký mới hoặc nộp giấy uỷ quyền ký, hồ sơ sẽ xuất hiện tại đây."
      />
    )
  }

  return (
    <div className="space-y-4">
      {reviews.map((review) => {
        const stage = reviewStageMeta(review.stage)
        const actions = getOrgReviewActions(review, userId)
        const taxMeta = review.taxVerification
          ? taxStatusMeta(review.taxVerification.taxStatus)
          : null
        const hasTitle = Boolean(review.taxVerification?.legalName)
        const showFooter =
          actions.canPropose || actions.canApprove || actions.blockedSameOperator

        return (
          <article
            key={review.reviewId}
            className="overflow-hidden rounded-lg border border-border bg-surface"
          >
            {/* Header */}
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

            {/* Body: clean divided rows, no nested boxes */}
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

              {/* Row 1: Tax verification & operator recheck / manual lookup (§11) */}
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

                  {review.stage !== "APPROVED" &&
                  review.stage !== "REJECTED" ? (
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      <Button
                        type="button"
                        variant="outline"
                        disabled={recheckTaxMutation.isPending}
                        onClick={() => void handleRecheckTax(review.reviewId)}
                      >
                        <span className="ms text-base">refresh</span>
                        <span>Tra lại MST</span>
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => openManualForm(review)}
                      >
                        <span>
                          {manualOpenId === review.reviewId
                            ? "Đóng form tra tay"
                            : "Ghi kết quả tra tay"}
                        </span>
                      </Button>
                    </div>
                  ) : null}
                </div>

                {manualOpenId === review.reviewId ? (
                  <form
                    onSubmit={(event) =>
                      void handleSubmitManualTax(event, review)
                    }
                    className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4"
                  >
                    <p className="text-caption text-text-secondary">
                      Ghi nhận kết quả tra cứu thủ công trên cổng chính thức của cơ quan thuế (lưu với phương thức tra tay, không gắn nhãn xác minh tự động).
                    </p>
                    <SegmentedControl
                      options={[
                        { key: "VALID_ACTIVE", label: "Đang hoạt động" },
                        { key: "INACTIVE", label: "Ngừng hoạt động" },
                        { key: "INVALID", label: "Không tồn tại" },
                      ]}
                      value={manualStatus}
                      onChange={(next) =>
                        setManualStatus(
                          next as "VALID_ACTIVE" | "INVALID" | "INACTIVE"
                        )
                      }
                      aria-label="Trạng thái thuế tra tay"
                    />
                    <div className="grid gap-3 md:grid-cols-3">
                      <TextInput
                        id={`manual-tax-name-${review.reviewId}`}
                        label="Tên pháp lý theo sổ thuế"
                        required
                        value={manualLegalName}
                        onChange={(event) =>
                          setManualLegalName(event.target.value)
                        }
                      />
                      <TextInput
                        id={`manual-tax-source-${review.reviewId}`}
                        label="Nguồn tra cứu"
                        required
                        placeholder="tracuunnt.gdt.gov.vn"
                        value={manualSource}
                        onChange={(event) =>
                          setManualSource(event.target.value)
                        }
                      />
                      <TextInput
                        id={`manual-tax-ref-${review.reviewId}`}
                        label="Link hoặc mã tra cứu"
                        required
                        placeholder="VD: https://tracuunnt.gdt.gov.vn/..."
                        value={manualRef}
                        onChange={(event) => setManualRef(event.target.value)}
                      />
                    </div>
                    <div className="flex justify-end gap-2">
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => setManualOpenId(null)}
                      >
                        <span>Huỷ</span>
                      </Button>
                      <Button
                        type="submit"
                        disabled={manualTaxMutation.isPending}
                      >
                        <span>
                          {manualTaxMutation.isPending
                            ? "Đang lưu…"
                            : "Lưu kết quả tra tay"}
                        </span>
                      </Button>
                    </div>
                  </form>
                ) : null}
              </div>

              {/* Row 2: Documents + Step 1 note/proposal in one balanced row */}
              <div className="grid gap-4 py-3.5 md:grid-cols-[auto_minmax(0,1fr)] md:items-start">
                <div className="space-y-1.5">
                  <div className="text-caption font-semibold text-text-primary">
                    {`Hồ sơ đính kèm (${review.documentIds.length})`}
                  </div>
                  {review.documentIds.length === 0 ? (
                    <p className="text-caption text-text-muted">
                      Không có tài liệu.
                    </p>
                  ) : (
                    <div className="flex flex-wrap gap-2">
                      {review.documentIds.map((docId, idx) => (
                        <Button
                          key={docId}
                          type="button"
                          variant="outline"
                          disabled={downloadingId === docId}
                          onClick={() =>
                            void handleDownload(review.reviewId, docId)
                          }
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
                      value={notes[review.reviewId] ?? ""}
                      onChange={(event) =>
                        setNotes((prev) => ({
                          ...prev,
                          [review.reviewId]: event.target.value,
                        }))
                      }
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

            {/* Footer */}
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
                        onClick={() =>
                          void handlePropose(review.reviewId, "REJECT")
                        }
                      >
                        <span>Đề xuất từ chối</span>
                      </Button>
                      <Button
                        type="button"
                        disabled={proposeMutation.isPending}
                        onClick={() =>
                          void handlePropose(review.reviewId, "APPROVE")
                        }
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
                        onClick={() =>
                          void handleApprove(review.reviewId, "REJECT_PROPOSAL")
                        }
                      >
                        <span>Trả về bước 1</span>
                      </Button>
                      <Button
                        type="button"
                        disabled={approveMutation.isPending}
                        onClick={() =>
                          void handleApprove(review.reviewId, "APPROVE")
                        }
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
      })}
    </div>
  )
}
