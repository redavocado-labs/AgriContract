import { useState } from "react"
import { useParams } from "react-router-dom"

import {
  PlotEditPanel,
  PlotEvidencePanel,
} from "@/features/seller-catalog/components/plot-actions-panel"
import { useMyPlots } from "@/features/seller-catalog/hooks/use-seller-catalog"
import { PROVINCE_LABELS } from "@/features/seller-catalog/lib/provinces"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"

export function SellerPlotDetailPage() {
  const { id = "" } = useParams()
  const [editing, setEditing] = useState(false)
  const query = useMyPlots(0)
  const plot = query.data?.content.find((item) => item.registryEntryId === id)

  if (query.isPending) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <Skeleton className="h-12 w-2/3" />
        <Skeleton className="h-64" />
      </AppPageShell>
    )
  }

  if (query.isError) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <ErrorState
          error={query.error}
          title="Chưa tải được thông tin lô đất"
          onRetry={() => void query.refetch()}
        />
      </AppPageShell>
    )
  }

  if (!plot) {
    return (
      <AppPageShell crumbs={[{ label: "Lô đất", to: "/seller/plots" }]}>
        <EmptyState
          title="Không tìm thấy lô đất"
          description="Kiểm tra lại đường dẫn hoặc quay về danh sách lô đất của bạn."
        />
      </AppPageShell>
    )
  }

  const underReview = plot.geoVerificationStatus === "PENDING"
  const provinceLabel =
    PROVINCE_LABELS[plot.declaredProvince] ?? plot.declaredProvince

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
          <div className="space-y-1">
            {underReview ? (
              <p className="text-caption text-text-muted">
                Đang trong quá trình xem xét — tạm khoá sửa lô.
              </p>
            ) : null}
            <Button
              variant="outline"
              disabled={underReview}
              onClick={() => setEditing((open) => !open)}
            >
              <span>{editing ? "Đóng sửa lô" : "Sửa lô"}</span>
            </Button>
          </div>
        }
      />

      {underReview ? (
        <NextStep
          tone="warn"
          heading="Lô đất đang được xác minh biến động"
          detail="Bạn có thể chuẩn bị sẵn trích lục địa chính và ảnh thực địa nếu vận hành yêu cầu bổ sung."
          cta="Quay về danh sách lô"
          to="/seller/plots"
        />
      ) : null}

      <TwoColumn
        aside={
          <>
            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                Kết luận hiện tại
              </h2>
              <KeyValueList
                items={[
                  {
                    label: "Sàng lọc EUDR",
                    value: (
                      <StatusBadge
                        variant={
                          plot.geoRiskLevel === "LOW_RISK"
                            ? "success"
                            : plot.geoRiskLevel === "HIGH_RISK"
                              ? "danger"
                              : "warning"
                        }
                      >
                        {plot.geoRiskLevel === "LOW_RISK"
                          ? "Đạt sàng lọc rừng"
                          : plot.geoRiskLevel === "HIGH_RISK"
                            ? "Chưa đạt sàng lọc EUDR"
                            : "Đang xác minh biến động"}
                      </StatusBadge>
                    ),
                  },
                  {
                    label: "Trách nhiệm người bán",
                    value: <StatusBadge variant="neutral">Chưa có vi phạm</StatusBadge>,
                  },
                  {
                    label: "Quyền sử dụng đất",
                    value: <StatusBadge variant="neutral">Theo hồ sơ khai báo</StatusBadge>,
                  },
                ]}
              />
              <p className="text-caption text-text-muted">
                Giấy xác nhận địa phương chứng minh tính hợp pháp nhưng không tự thay đổi kết luận sàng lọc rừng EUDR.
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
        <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
          <h2 className="text-h2 font-bold text-text-primary">
            Ba lớp kiểm tra
          </h2>
          <KeyValueList
            items={[
              {
                label: "Lớp 1 · Mốc rừng 2020",
                value: (
                  <StatusBadge
                    variant={
                      plot.geoRiskLevel === "LOW_RISK"
                        ? "success"
                        : plot.geoRiskLevel === "HIGH_RISK"
                          ? "danger"
                          : "neutral"
                    }
                  >
                    {plot.geoRiskLevel === "LOW_RISK"
                      ? "Đạt sàng lọc rừng"
                      : plot.geoRiskLevel === "HIGH_RISK"
                        ? "Chưa đạt sàng lọc EUDR"
                        : "Chưa đủ dữ liệu"}
                  </StatusBadge>
                ),
              },
              {
                label: "Lớp 2 · Biến động che phủ",
                value: (
                  <StatusBadge variant={underReview ? "warning" : "neutral"}>
                    {underReview ? "Đang xác minh biến động" : "Chưa có cảnh báo"}
                  </StatusBadge>
                ),
              },
              {
                label: "Lớp 3 · Địa chính & ảnh thực địa",
                value: <StatusBadge variant="neutral">Theo hồ sơ tải lên</StatusBadge>,
              },
            ]}
          />
        </section>

        {editing ? (
          <PlotEditPanel
            plot={plot}
            disabled={underReview}
            onClose={() => setEditing(false)}
          />
        ) : null}

        <PlotEvidencePanel plot={plot} />
      </TwoColumn>
    </AppPageShell>
  )
}
