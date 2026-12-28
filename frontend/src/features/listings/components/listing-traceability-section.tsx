import { lazy, Suspense } from "react"

import {
  formatHectares,
  geoRiskLabel,
  verificationLevelLabel,
} from "@/features/plots"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Listing, ListingPlot } from "../api/listings"
import { regionCoordinates } from "../presentation"

const PlotMap = lazy(() =>
  import("@/features/plots").then((module) => ({ default: module.PlotMap }))
)

const reviewOutcomeLabel: Record<
  NonNullable<ListingPlot["reviewOutcome"]>,
  { text: string; variant: "warning" | "success" | "danger" }
> = {
  UNDER_REVIEW: { text: "Đang được Điều phối viên xem xét", variant: "warning" },
  ACCEPTED: { text: "Điều phối viên đã xem xét", variant: "success" },
  RISK_CONFIRMED: { text: "Điều phối viên đã xác nhận rủi ro", variant: "danger" },
}

function ListingPlots({ plots }: { plots: ListingPlot[] }) {
  if (!plots.length) {
    return (
      <p className="text-meta text-text-secondary">
        Bên bán chưa khai báo lô đất cụ thể cho nguồn hàng này.
      </p>
    )
  }
  const total = plots.reduce((sum, plot) => sum + (plot.areaHectares ?? 0), 0)
  return (
    <div className="space-y-3">
      <p className="text-meta text-text-secondary">
        {`${plots.length} lô, tổng diện tích khai báo ${formatHectares(total)}.`}
      </p>
      <ul className="divide-y divide-border-soft rounded-lg border border-border bg-surface">
        {plots.map((plot) => (
          <li key={plot.registryEntryId} className="space-y-2 px-5 py-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-h3 font-bold text-text-primary">
                {plot.householdLabel}
              </span>
              <span className="text-meta text-text-secondary whitespace-nowrap">
                {`${formatHectares(plot.areaHectares)}${
                  plot.geometryType === "POLYGON"
                    ? " · Ranh giới lô"
                    : " khai báo · Điểm định vị"
                }`}
              </span>
            </div>
            <div className="flex flex-wrap gap-2">
              <StatusBadge
                variant={
                  plot.verificationLevel === "CADASTRAL_BACKED"
                    ? "success"
                    : "neutral"
                }
              >
                {verificationLevelLabel[plot.verificationLevel]}
              </StatusBadge>
              <StatusBadge
                variant={
                  plot.geoRiskLevel === "HIGH_RISK"
                    ? "danger"
                    : plot.geoRiskLevel === "LOW_RISK"
                      ? "success"
                      : "neutral"
                }
              >
                {plot.geoRiskLevel
                  ? geoRiskLabel[plot.geoRiskLevel]
                  : "Chưa đánh giá rủi ro rừng"}
              </StatusBadge>
              {plot.fieldPhotoVerified ? (
                <StatusBadge variant="success">
                  Đã xác minh bằng ảnh thực địa
                </StatusBadge>
              ) : null}
              {plot.reviewOutcome ? (
                <StatusBadge
                  variant={reviewOutcomeLabel[plot.reviewOutcome].variant}
                >
                  {reviewOutcomeLabel[plot.reviewOutcome].text}
                </StatusBadge>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
    </div>
  )
}

export function ListingTraceabilitySection({ listing }: { listing: Listing }) {
  return (
    <section className="space-y-3">
      <h2 className="text-h2 font-bold text-text-primary">Vùng trồng</h2>
      {listing.regionText ||
      listing.warehouseLocation ||
      (listing.plots?.length ?? 0) > 0 ? (
        <div className="rounded-lg border border-border bg-surface p-5">
          <Suspense fallback={<Skeleton className="h-80" />}>
            <PlotMap
              plot={{
                registryEntryId: listing.listingId,
                sellerId: listing.sellerId,
                householdLabel: regionCoordinates(
                  listing.regionText,
                  listing.warehouseLocation
                ).label,
                geometryType: "POINT",
                areaHectares: null,
                geometry: {
                  type: "Point",
                  coordinates: regionCoordinates(
                    listing.regionText,
                    listing.warehouseLocation
                  ).coordinates,
                },
              }}
              others={[]}
              pointZoom={10}
              caption="Bản đồ hiển thị vị trí theo vùng nguyên liệu; ranh giới chi tiết từng lô nằm trong gói truy xuất khi ký hợp đồng."
            />
          </Suspense>
        </div>
      ) : null}
      <ListingPlots plots={listing.plots ?? []} />
    </section>
  )
}
