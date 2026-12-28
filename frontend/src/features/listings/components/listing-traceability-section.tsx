import { lazy, Suspense } from "react"

import {
  formatHectares,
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
  string
> = {
  UNDER_REVIEW: "Điều phối viên đang xem xét",
  ACCEPTED: "Điều phối viên đã xem xét",
  RISK_CONFIRMED: "Điều phối viên đã xác nhận rủi ro",
}

const riskShort: Record<
  NonNullable<ListingPlot["geoRiskLevel"]>,
  { text: string; variant: "success" | "danger" | "neutral" }
> = {
  LOW_RISK: { text: "Thấp", variant: "success" },
  HIGH_RISK: { text: "Cao", variant: "danger" },
  INCONCLUSIVE: { text: "Chưa kết luận", variant: "neutral" },
}

function riskSummary(plots: ListingPlot[]) {
  const low = plots.filter((plot) => plot.geoRiskLevel === "LOW_RISK").length
  const high = plots.filter((plot) => plot.geoRiskLevel === "HIGH_RISK").length
  const rest = plots.length - low - high
  return [
    low ? `${low} lô rủi ro phá rừng thấp` : null,
    high ? `${high} lô rủi ro cao` : null,
    rest ? `${rest} lô chưa kết luận` : null,
  ]
    .filter(Boolean)
    .join(", ")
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
        {`${plots.length} lô, tổng diện tích khai báo ${formatHectares(total)}: ${riskSummary(plots)}.`}
      </p>
      <div className="overflow-x-auto rounded-lg border border-border bg-surface">
        <table className="w-full border-collapse text-left text-meta max-sm:block">
          <thead className="max-sm:hidden">
            <tr className="border-b border-border-soft text-text-muted">
              <th className="py-3 pr-4 pl-5 font-medium" scope="col">Hộ sản xuất</th>
              <th className="px-4 py-3 text-right font-medium" scope="col">Diện tích</th>
              <th className="px-4 py-3 font-medium" scope="col">Xác minh</th>
              <th className="py-3 pr-5 pl-4 font-medium" scope="col">Rủi ro phá rừng</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-soft max-sm:block">
            {plots.map((plot) => {
              const risk = plot.geoRiskLevel ? riskShort[plot.geoRiskLevel] : null
              return (
                <tr key={plot.registryEntryId} className="align-top max-sm:grid max-sm:grid-cols-2 max-sm:gap-x-4 max-sm:gap-y-2 max-sm:px-4 max-sm:py-3">
                  <th
                    className="py-3 pr-4 pl-5 font-semibold text-text-primary max-sm:col-span-2 max-sm:p-0"
                    scope="row"
                  >
                    {plot.householdLabel}
                  </th>
                  <td data-label="Diện tích" className="px-4 py-3 text-right whitespace-nowrap text-text-primary tabular-nums max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatHectares(plot.areaHectares)}
                  </td>
                  <td data-label="Xác minh" className="px-4 py-3 text-text-primary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {verificationLevelLabel[plot.verificationLevel]}
                    {plot.fieldPhotoVerified ? (
                      <div className="text-caption text-text-secondary">
                        Có ảnh thực địa
                      </div>
                    ) : null}
                  </td>
                  <td data-label="Rủi ro phá rừng" className="py-3 pr-5 pl-4 max-sm:col-span-2 max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    <StatusBadge variant={risk?.variant ?? "neutral"}>
                      {risk?.text ?? "Chưa đánh giá rủi ro rừng"}
                    </StatusBadge>
                    {plot.reviewOutcome ? (
                      <div className="mt-1 text-caption text-text-secondary">
                        {reviewOutcomeLabel[plot.reviewOutcome]}
                      </div>
                    ) : null}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </div>
  )
}

export function ListingTraceabilitySection({ listing }: { listing: Listing }) {
  const hasMap = Boolean(
    listing.regionText ||
      listing.warehouseLocation ||
      (listing.plots?.length ?? 0) > 0
  )
  return (
    <section className="space-y-3">
      <h2 className="text-h2 font-bold text-text-primary">Vùng trồng</h2>
      <ListingPlots plots={listing.plots ?? []} />
      {hasMap ? (
        <details className="group">
          <summary className="cursor-pointer text-meta font-semibold text-primary">
            Xem vị trí vùng trồng trên bản đồ
          </summary>
          <div className="mt-3">
            <Suspense fallback={<Skeleton className="h-56" />}>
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
                heightClassName="h-64"
                caption="Vị trí theo vùng nguyên liệu. Ranh giới từng lô có trong gói truy xuất khi ký."
              />
            </Suspense>
          </div>
        </details>
      ) : null}
    </section>
  )
}
