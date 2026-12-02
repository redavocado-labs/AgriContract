import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  usePlotEudrAssessment,
  useUploadPlotLegalDocument,
} from "../hooks/use-eudr"
import {
  EUDR_DISCLAIMER,
  eudrStatusMeta,
  LAYER2_QUESTION_LABEL,
  LEGAL_DOC_KIND_LABEL,
  satelliteChangeMeta,
} from "../lib/presentation"

interface PlotEudrLayersPanelProps {
  registryEntryId: string
}

export function PlotEudrLayersPanel({
  registryEntryId,
}: PlotEudrLayersPanelProps) {
  const toast = useToast()
  const query = usePlotEudrAssessment(registryEntryId)
  const uploadMutation = useUploadPlotLegalDocument(registryEntryId)

  const [showQuestions, setShowQuestions] = useState(false)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [docKind, setDocKind] = useState<
    "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER"
  >("LAND_USE_CERTIFICATE")
  const [selectedFile, setSelectedFile] = useState<File | null>(null)

  async function handleUpload(event: React.FormEvent) {
    event.preventDefault()
    if (!selectedFile) return
    if (selectedFile.size > 10 * 1024 * 1024) {
      toast.add({ title: "Tệp vượt quá giới hạn 10 MB.", type: "error" })
      return
    }
    try {
      await uploadMutation.mutateAsync({ kind: docKind, file: selectedFile })
      setSelectedFile(null)
      setUploadOpen(false)
      toast.add({
        title: "Đã tải lên giấy tờ pháp lý đất cho lô.",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  if (query.isPending) {
    return <Skeleton className="h-56 w-full rounded-lg" />
  }

  if (query.isError) {
    return (
      <ErrorState
        error={query.error}
        title="Chưa tải được kết quả sàng lọc EUDR 3 tầng"
        onRetry={() => void query.refetch()}
      />
    )
  }

  const data = query.data
  if (!data) return null

  const overallMeta = eudrStatusMeta(data.labels.eudrStatus)
  const satMeta = satelliteChangeMeta(data.labels.satelliteChange)

  return (
    <section className="overflow-hidden rounded-lg border border-border bg-surface">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border-soft px-5 py-4">
        <div className="space-y-0.5">
          <h2 className="text-h2 font-bold text-text-primary">
            Sàng lọc EUDR 3 tầng
          </h2>
          <p className="text-caption text-text-secondary">
            {data.labels.lastCheckedAt
              ? `Cập nhật ${vietnamTime(data.labels.lastCheckedAt).replace(" (giờ Việt Nam)", "")}`
              : "Đang chờ kết quả sàng lọc tự động"}
          </p>
        </div>
        <StatusBadge variant={overallMeta.variant}>
          {overallMeta.label}
        </StatusBadge>
      </div>

      {/* Divided layers — compact, zero nested gray boxes */}
      <div className="divide-y divide-border-soft px-5">
        {/* Layer 1 */}
        <div className="grid gap-2 py-4 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
          <div className="space-y-0.5">
            <div className="text-meta font-semibold text-text-primary">
              Tầng 1 — Bản đồ rủi ro rừng (mốc 31/12/2020)
            </div>
            <p className="text-caption text-text-secondary">
              {data.layer1.geoRiskLevel === "LOW_RISK"
                ? "Lô đất nằm ngoài vùng cảnh báo rừng tự nhiên."
                : "Lô đất giao cắt vùng cảnh báo, chuyển sang đối chiếu vệ tinh tầng 2."}
            </p>
          </div>
          <StatusBadge
            variant={
              data.layer1.geoRiskLevel === "LOW_RISK"
                ? "success"
                : data.layer1.geoRiskLevel === "HIGH_RISK"
                  ? "danger"
                  : "warning"
            }
          >
            {data.layer1.geoRiskLevel === "LOW_RISK"
              ? "Rủi ro thấp"
              : data.layer1.geoRiskLevel === "HIGH_RISK"
                ? "Cần đối chiếu tầng 2"
                : "Chưa đủ dữ liệu"}
          </StatusBadge>
        </div>

        {/* Layer 2 */}
        <div className="space-y-3 py-4">
          <div className="grid gap-2 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
            <div className="space-y-0.5">
              <div className="text-meta font-semibold text-text-primary">
                Tầng 2 — Đối chiếu vệ tinh cây lâu năm
              </div>
              <p className="text-caption text-text-secondary">
                {[
                  data.labels.changeYear
                    ? `Năm biến động: ${data.labels.changeYear}`
                    : null,
                  data.labels.changeAreaHectares != null
                    ? `Diện tích: ${data.labels.changeAreaHectares} ha`
                    : null,
                ]
                  .filter(Boolean)
                  .join(" · ") ||
                  (data.labels.satelliteChange === "NOT_RUN"
                    ? "Không cần đối chiếu bổ sung vì tầng 1 đạt rủi ro thấp."
                    : "Đối chiếu 4 tiêu chí độ che phủ và biến động tán cây.")}
              </p>
            </div>
            <StatusBadge variant={satMeta.variant}>{satMeta.label}</StatusBadge>
          </div>

          {data.layer2Questions.length > 0 ? (
            <div className="space-y-2">
              <button
                type="button"
                className="inline-flex items-center gap-1 text-caption font-semibold text-primary hover:underline"
                onClick={() => setShowQuestions((v) => !v)}
              >
                <span className="ms text-base" aria-hidden="true">
                  {showQuestions ? "expand_less" : "expand_more"}
                </span>
                <span>
                  {showQuestions
                    ? "Ẩn chi tiết 4 tiêu chí vệ tinh"
                    : "Xem chi tiết 4 tiêu chí vệ tinh"}
                </span>
              </button>

              {showQuestions ? (
                <div className="divide-y divide-border-soft rounded-md border border-border-soft bg-surface-subtle px-4">
                  {data.layer2Questions.map((q) => (
                    <div
                      key={q.question}
                      className="grid gap-2 py-2.5 text-caption md:grid-cols-[minmax(0,1fr)_auto] md:items-center"
                    >
                      <div className="space-y-0.5">
                        <div className="font-semibold text-text-primary">
                          {LAYER2_QUESTION_LABEL[q.question]}
                        </div>
                        <div className="text-text-muted">
                          {`Ngưỡng ${q.thresholdPercent}% · ${q.datasets
                            .map((d) => `${d.name} (${d.coveragePercent}%)`)
                            .join(", ")}`}
                        </div>
                      </div>
                      <StatusBadge variant={q.answer ? "warning" : "success"}>
                        {q.answer ? "Có" : "Không"}
                      </StatusBadge>
                    </div>
                  ))}
                </div>
              ) : null}
            </div>
          ) : null}
        </div>

        {/* Layer 3 — Legal documents */}
        <div className="space-y-3 py-4">
          <div className="grid gap-2 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
            <div className="space-y-0.5">
              <div className="text-meta font-semibold text-text-primary">
                Tầng 3 — Giấy tờ pháp lý sử dụng đất
              </div>
              <p className="text-caption text-text-secondary">
                Chỉ chia sẻ với bên mua khi bạn chấp thuận trong gói bằng chứng hợp đồng.
              </p>
            </div>
            <Button
              type="button"
              variant="outline"
              onClick={() => setUploadOpen((v) => !v)}
            >
              <span className="ms text-base" aria-hidden="true">
                {uploadOpen ? "close" : "upload_file"}
              </span>
              <span>
                {uploadOpen ? "Đóng tải tệp" : "Nộp giấy tờ pháp lý"}
              </span>
            </Button>
          </div>

          {data.legalDocuments.length > 0 ? (
            <div className="divide-y divide-border-soft rounded-md border border-border-soft">
              {data.legalDocuments.map((doc) => (
                <div
                  key={doc.fileId}
                  className="flex flex-wrap items-center justify-between gap-2 px-3.5 py-2.5 text-caption"
                >
                  <div className="space-y-0.5">
                    <div className="font-semibold text-text-primary">
                      {LEGAL_DOC_KIND_LABEL[doc.kind]}
                    </div>
                    <div className="text-text-muted">
                      {`Tải lên ${vietnamTime(doc.uploadedAt).replace(" (giờ Việt Nam)", "")}`}
                    </div>
                  </div>
                  <StatusBadge
                    variant={
                      doc.checkedAgainstPlot === true
                        ? "success"
                        : doc.checkedAgainstPlot === false
                          ? "danger"
                          : "neutral"
                    }
                  >
                    {doc.checkedAgainstPlot === true
                      ? "Đã đối chiếu khớp lô"
                      : doc.checkedAgainstPlot === false
                        ? "Chưa khớp lô"
                        : "Chờ đối chiếu"}
                  </StatusBadge>
                </div>
              ))}
            </div>
          ) : null}

          {uploadOpen ? (
            <form
              onSubmit={(event) => void handleUpload(event)}
              className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4"
            >
              <SegmentedControl
                options={[
                  {
                    key: "LAND_USE_CERTIFICATE",
                    label: "Sổ đỏ / GCN QSDĐ",
                  },
                  {
                    key: "LOCAL_AUTHORITY_LETTER",
                    label: "Xác nhận địa phương",
                  },
                ]}
                value={docKind}
                onChange={(next) =>
                  setDocKind(
                    next as "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER"
                  )
                }
                aria-label="Loại giấy tờ pháp lý đất"
              />
              <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
                <label className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-md border border-dashed border-border bg-surface px-3.5 py-2 text-caption text-text-secondary hover:bg-surface-muted">
                  <span className="ms text-base text-primary">attach_file</span>
                  <span className="truncate">
                    {selectedFile
                      ? selectedFile.name
                      : "Chọn tệp PDF, JPG hoặc PNG (tối đa 10 MB)"}
                  </span>
                  <input
                    type="file"
                    accept=".pdf,.jpg,.jpeg,.png"
                    aria-label="Chọn tệp giấy tờ pháp lý đất"
                    className="sr-only"
                    onChange={(event) =>
                      setSelectedFile(event.target.files?.[0] ?? null)
                    }
                  />
                </label>
                <Button
                  type="submit"
                  disabled={!selectedFile || uploadMutation.isPending}
                >
                  <span>
                    {uploadMutation.isPending
                      ? "Đang tải lên…"
                      : "Tải giấy tờ lên"}
                  </span>
                </Button>
              </div>
            </form>
          ) : null}
        </div>
      </div>

      <div className="border-t border-border-soft bg-surface-subtle px-5 py-2.5 text-caption text-text-muted">
        {EUDR_DISCLAIMER}
      </div>
    </section>
  )
}
