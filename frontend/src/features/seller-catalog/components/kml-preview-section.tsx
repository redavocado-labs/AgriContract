import { lazy, Suspense } from "react"
import type { PlotGeoJson, PlotGeometryView } from "@/features/plots"
import { Banner } from "@/shared/ui/banner"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { PlotImportPreview, PlotImportPreviewItem } from "../api/inventory"
import { kmlReasonLabel } from "../lib/kml-reasons"

const LazyPlotMap = lazy(() =>
  import("@/features/plots").then((m) => ({ default: m.PlotMap }))
)

function toPlotGeoJson(raw: Record<string, unknown> | null): PlotGeoJson | null {
  if (!raw) return null
  if (
    raw.type === "Point" &&
    Array.isArray(raw.coordinates) &&
    raw.coordinates.length >= 2 &&
    typeof raw.coordinates[0] === "number" &&
    typeof raw.coordinates[1] === "number"
  ) {
    return {
      type: "Point",
      coordinates: [raw.coordinates[0], raw.coordinates[1]],
    }
  }
  if (raw.type === "Polygon" && Array.isArray(raw.coordinates)) {
    const rings = raw.coordinates as unknown[]
    const valid = rings
      .filter((ring): ring is unknown[] => Array.isArray(ring) && ring.length > 0)
      .map((ring) =>
        ring
          .filter(
            (pt): pt is [number, number] =>
              Array.isArray(pt) &&
              pt.length >= 2 &&
              typeof pt[0] === "number" &&
              typeof pt[1] === "number"
          )
          .map((pt): [number, number] => [pt[0], pt[1]])
      )
      .filter((ring) => ring.length > 0)
    if (valid.length > 0) {
      return { type: "Polygon", coordinates: valid }
    }
  }
  if (raw.type === "MultiPolygon" && Array.isArray(raw.coordinates)) {
    const firstPoly = (raw.coordinates as unknown[])[0]
    if (Array.isArray(firstPoly)) {
      return toPlotGeoJson({ type: "Polygon", coordinates: firstPoly })
    }
  }
  return null
}

function toGeometryViews(items: PlotImportPreviewItem[]): PlotGeometryView[] {
  const views: PlotGeometryView[] = []
  items.forEach((item, index) => {
    const geometry = toPlotGeoJson(item.geoJson)
    if (!geometry) return
    views.push({
      registryEntryId: `preview-${index}`,
      sellerId: "preview",
      householdLabel: item.placemark || `Lô ${index + 1}`,
      geometryType: geometry.type === "Point" ? "POINT" : "POLYGON",
      geometry,
      areaHectares: item.areaHectares,
    })
  })
  return views
}

export function KmlPreviewSection({
  preview,
}: {
  preview: PlotImportPreview
}) {
  const okCount = preview.plots.filter((p) => p.ok).length
  const errorCount = preview.plots.length - okCount
  // problems first: they are what the seller has to act on
  const ordered = [...preview.plots].sort((a, b) => Number(a.ok) - Number(b.ok))
  const views = toGeometryViews(preview.plots)
  const primary = views[0]
  const others = views.slice(1).map((view) => ({
    ...view,
    overlapPercent: 0,
  }))

  return (
    <div className="space-y-3 rounded-md border border-border bg-surface-muted p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-body-sm font-semibold text-text-primary">
          {`Kết quả xem trước: ${okCount} lô hợp lệ${errorCount > 0 ? ` · ${errorCount} lô có vấn đề` : ""}`}
        </p>
        <StatusBadge variant={errorCount === 0 && okCount > 0 ? "success" : "warning"}>
          Chưa lưu
        </StatusBadge>
      </div>

      {preview.plots.length === 0 ? (
        <Banner variant="danger" role="alert">
          Không tìm thấy lô đất nào trong tệp KML.
        </Banner>
      ) : (
        <ul className="divide-y divide-border-soft rounded-md border border-border-soft bg-surface">
          {ordered.map((item, idx) => (
            <li
              key={`${item.placemark}-${idx}`}
              className="space-y-1 px-3 py-2.5 text-caption"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-text-primary">
                  {item.placemark || `Lô #${idx + 1}`}
                </span>
                <div className="flex items-center gap-2">
                  {item.areaHectares !== null ? (
                    <span className="text-text-secondary">
                      {`${item.areaHectares.toLocaleString("vi-VN", { maximumFractionDigits: 2 })} ha`}
                    </span>
                  ) : null}
                  <StatusBadge variant={item.ok ? "success" : "danger"}>
                    {item.ok ? "Hợp lệ" : "Có vấn đề"}
                  </StatusBadge>
                </div>
              </div>
              {item.reason ? (
                <p className="break-words text-danger">
                  {kmlReasonLabel(item.reason)}
                </p>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {okCount === 0 ? (
        <Banner variant="danger" role="alert">
          Không có lô đất hợp lệ nào để nhập. Vui lòng chỉnh sửa tệp KML trước
          khi xác nhận.
        </Banner>
      ) : null}
      {primary ? (
        <Suspense fallback={<Skeleton className="h-52" />}>
          <LazyPlotMap
            plot={primary}
            others={others}
            heightClassName="h-52"
            caption="Bản đồ xem trước ranh giới KML. Chưa có lô đất nào được lưu cho tới khi bạn xác nhận."
          />
        </Suspense>
      ) : null}
    </div>
  )
}
