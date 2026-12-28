import { useState } from "react"

import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { usePlotEudrAssessment } from "../hooks/use-eudr"
import {
  EUDR_DISCLAIMER,
  eudrStatusMeta,
  LAYER2_QUESTION_LABEL,
  satelliteChangeMeta,
} from "../lib/presentation"
import { PlotLegalDocumentsLayer } from "./plot-legal-documents-layer"

interface PlotEudrLayersPanelProps {
  registryEntryId: string
}

export function PlotEudrLayersPanel({
  registryEntryId,
}: PlotEudrLayersPanelProps) {
  const query = usePlotEudrAssessment(registryEntryId)
  const [showQuestions, setShowQuestions] = useState(false)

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

      <div className="divide-y divide-border-soft px-5">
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
                    ? `Diện tích: ${data.labels.changeAreaHectares.toLocaleString("vi-VN")} ha`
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
                          {`Ngưỡng ${q.thresholdPercent} % · ${q.datasets
                            .map((d) => `${d.name} (${d.coveragePercent} %)`)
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

        <PlotLegalDocumentsLayer
          registryEntryId={registryEntryId}
          legalDocuments={data.legalDocuments}
        />
      </div>

      <div className="border-t border-border-soft bg-surface-subtle px-5 py-2.5 text-caption text-text-muted">
        {EUDR_DISCLAIMER}
      </div>
    </section>
  )
}
