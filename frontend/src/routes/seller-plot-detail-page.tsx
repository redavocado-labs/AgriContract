import { useState } from "react"
import { useParams } from "react-router-dom"

import {
  eudrStatusMeta,
  legalLandUseMeta,
  PlotEudrLayersPanel,
  sellerResponsibilityMeta,
  usePlotEudrAssessment,
} from "@/features/eudr"
import { provinceNameByCode, useProvinces } from "@/features/listings"
import {
  PlotEditPanel,
  PlotEvidencePanel,
} from "@/features/seller-catalog/components/plot-actions-panel"
import { PlotFilesSection } from "@/features/seller-catalog/components/plot-files-section"
import { useMyPlots } from "@/features/seller-catalog/hooks/use-seller-catalog"
import { hasOpenReview } from "@/features/seller-catalog/lib/plot-labels"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton, SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

export function SellerPlotDetailPage() {
  const { id = "" } = useParams()
  const [editing, setEditing] = useState(false)
  const query = useMyPlots(0)
  const provincesQuery = useProvinces()
  const plot = query.data?.content.find((item) => item.registryEntryId === id)
  const eudrQuery = usePlotEudrAssessment(
    plot?.registryEntryId ?? "",
    Boolean(plot)
  )

  if (query.isPending) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <Skeleton className="h-12 w-2/3" />
        <SkeletonPanel className="h-64" />
      </AppPageShell>
    )
  }

  if (query.isError) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <ErrorState
          error={query.error}
          entityName="lô đất"
          backHref="/seller/plots"
          backLabel="Về danh sách lô đất"
          onRetry={() => void query.refetch()}
        />
      </AppPageShell>
    )
  }

  if (!plot) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <ErrorState
          kind="not_found"
          entityName="lô đất"
          backHref="/seller/plots"
          backLabel="Về danh sách lô đất"
        />
      </AppPageShell>
    )
  }

  // D111: an open UC12 review locks the shape like a pending forest check; the server answers 409 PLOT_UNDER_REVIEW
  const underReview = plot.geoVerificationStatus === "PENDING" || hasOpenReview(plot)
  const needsEvidence = plot.review?.status === "NEEDS_EVIDENCE"
  const provinceLabel = provinceNameByCode(
    provincesQuery.data,
    plot.declaredProvince
  )
  const eudrLabels = eudrQuery.data?.labels
  const overallMeta = eudrLabels
    ? eudrStatusMeta(eudrLabels.eudrStatus)
    : plot.geoRiskLevel === "LOW_RISK"
      ? { label: "Đạt sàng lọc EUDR", variant: "success" as const }
      : plot.geoRiskLevel === "HIGH_RISK"
        ? { label: "Chưa đạt sàng lọc EUDR", variant: "danger" as const }
        : needsEvidence
          ? { label: "Cần bổ sung bằng chứng", variant: "warning" as const }
          : { label: "Đang xác minh biến động", variant: "warning" as const }
  const landMeta = eudrLabels
    ? legalLandUseMeta(eudrLabels.legalLandUse)
    : { label: "Chưa đối chiếu giấy tờ", variant: "neutral" as const }
  const respMeta = eudrLabels
    ? sellerResponsibilityMeta(eudrLabels.sellerResponsibility)
    : { label: "Chưa xác định", variant: "neutral" as const }

  return (
    <AppPageShell crumbs={[]}>
      <title>{`${plot.householdLabel} — AgriContract`}</title>

      <PageHeader
        crumbs={[
          { label: "Lô đất của tôi", to: "/seller/plots" },
          { label: plot.householdLabel },
        ]}
        title={plot.householdLabel}
        subtitle={`${provinceLabel} · ${plot.source === "KML_IMPORT" ? "Đa giác KML" : "Ghim GPS"}`}
        action={
          <div className="flex flex-col gap-1 sm:items-end">
            <Button
              variant="outline"
              disabled={underReview}
              onClick={() => setEditing((open) => !open)}
            >
              <span>{editing ? "Đóng sửa lô" : "Sửa lô"}</span>
            </Button>
            {underReview ? (
              <p className="text-caption text-text-muted">
                Đang xem xét — tạm khoá sửa lô.
              </p>
            ) : null}
          </div>
        }
      />

      {underReview ? (
        <NextStep
          tone="warn"
          heading={
            needsEvidence
              ? "Cần bổ sung bằng chứng: tải trích lục địa chính hoặc chụp ảnh tại vườn."
              : "Lô đất đang được xác minh biến động"
          }
          detail={
            needsEvidence
              ? "Nộp bằng chứng ở mục Hồ sơ lớp 3 bên dưới. Lô vẫn tạm khoá sửa cho đến khi vận hành xem xét xong."
              : "Bạn có thể chuẩn bị sẵn trích lục địa chính và ảnh thực địa nếu vận hành yêu cầu bổ sung."
          }
          cta="Quay về danh sách lô"
          to="/seller/plots"
        />
      ) : null}

      <TwoColumn
        aside={
          <>
            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                3 kết luận độc lập
              </h2>
              <KeyValueList
                layout="stacked"
                variant="plain"
                items={[
                  {
                    label: "1. Sàng lọc EUDR",
                    value: (
                      <StatusBadge variant={overallMeta.variant}>
                        {overallMeta.label}
                      </StatusBadge>
                    ),
                  },
                  {
                    label: "2. Pháp lý sử dụng đất",
                    value: (
                      <StatusBadge variant={landMeta.variant}>
                        {landMeta.label}
                      </StatusBadge>
                    ),
                  },
                  {
                    label: "3. Trách nhiệm bên bán",
                    value: (
                      <StatusBadge variant={respMeta.variant}>
                        {respMeta.label}
                      </StatusBadge>
                    ),
                  },
                ]}
              />
              <p className="text-caption text-text-muted">
                Giấy tờ sử dụng đất chứng minh tính hợp pháp nhưng không tự chuyển kết luận sàng lọc EUDR sang Đạt.
              </p>
            </section>

            <section className="space-y-2 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                Đang dùng trong
              </h2>
              <p className="text-meta text-text-secondary">
                Thông tin tin bán đang gắn lô đất này sẽ hiển thị khi có tin mở bán.
              </p>
            </section>
          </>
        }
      >
        <PlotEudrLayersPanel registryEntryId={plot.registryEntryId} />

        {editing ? (
          <PlotEditPanel
            plot={plot}
            disabled={underReview}
            onClose={() => setEditing(false)}
          />
        ) : null}

        <PlotEvidencePanel plot={plot} />
        <PlotFilesSection registryEntryId={plot.registryEntryId} />
      </TwoColumn>
    </AppPageShell>
  )
}
