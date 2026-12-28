import "leaflet/dist/leaflet.css"

import { useEffect, useMemo, useState } from "react"
import { latLngBounds, type LatLngExpression } from "leaflet"
import { CircleMarker, MapContainer, Polygon, TileLayer, Tooltip, useMap } from "react-leaflet"

import { cn } from "@/shared/lib/utils"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import type { PlotGeometryView } from "../api/plot-reviews"

const REVIEWED = "var(--color-warning)"
const OTHER = "var(--color-info)"

type Other = PlotGeometryView & { overlapPercent: number }
type MapLayer = "satellite" | "street"

const TILE_LAYERS: Record<MapLayer, { url: string; attribution: string }> = {
  satellite: {
    url: "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
    attribution: "Tiles &copy; Esri",
  },
  street: {
    url: "https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png",
    attribution: "&copy; OpenStreetMap contributors",
  },
}

function toLatLng([lng, lat]: [number, number]): [number, number] {
  return [lat, lng]
}

function collectPoints(plot: PlotGeometryView): [number, number][] {
  const g = plot.geometry
  if (g.type === "Point") return [toLatLng(g.coordinates)]
  return g.coordinates.flat().map(toLatLng)
}

function FitView({
  points,
  pointZoom = 16,
}: {
  points: [number, number][]
  pointZoom?: number
}) {
  const map = useMap()

  useEffect(() => {
    const first = points[0]
    if (!first) return
    const bounds = latLngBounds(points)
    if (bounds.getNorthEast().equals(bounds.getSouthWest())) {
      map.setView(first, pointZoom)
    } else {
      map.fitBounds(bounds, { padding: [32, 32], maxZoom: 17 })
    }
  }, [map, points, pointZoom])

  return null
}

function renderShape(
  p: PlotGeometryView,
  color: string,
  label: string
) {
  const g = p.geometry
  if (g.type === "Point") {
    return (
      <CircleMarker
        key={p.registryEntryId}
        center={toLatLng(g.coordinates)}
        radius={8}
        pathOptions={{
          color,
          fillColor: color,
          fillOpacity: 0.35,
          weight: 2,
        }}
      >
        <Tooltip>{label}</Tooltip>
      </CircleMarker>
    )
  }

  const positions: LatLngExpression[][] = g.coordinates.map((ring) =>
    ring.map(toLatLng)
  )
  return (
    <Polygon
      key={p.registryEntryId}
      positions={positions}
      pathOptions={{
        color,
        fillColor: color,
        fillOpacity: 0.28,
        weight: 2,
      }}
    >
      <Tooltip>{label}</Tooltip>
    </Polygon>
  )
}

/**
 * UC12: interactive Leaflet map showing the reviewed plot and any overlapping
 * plots from other sellers on satellite or street tiles.
 */
export default function PlotMap({
  plot,
  others,
  pointZoom = 16,
  caption,
  heightClassName = "h-80",
}: {
  plot: PlotGeometryView
  others: Other[]
  pointZoom?: number
  caption?: string
  /** Map height; listing detail uses a shorter map than the plot pages. */
  heightClassName?: string
}) {
  const [layer, setLayer] = useState<MapLayer>("satellite")

  const allPoints = useMemo(
    () => [plot, ...others].flatMap(collectPoints),
    [plot, others]
  )

  const center: [number, number] = allPoints[0] ?? [12.6667, 108.05]
  const tile = TILE_LAYERS[layer]

  return (
    <figure className="space-y-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="font-mono text-caption text-text-secondary">
          {center[0].toFixed(5)}, {center[1].toFixed(5)}
        </span>
        <SegmentedControl
          aria-label="Chế độ bản đồ"
          value={layer}
          onChange={(key) => setLayer(key as MapLayer)}
          options={[
            { key: "satellite", label: "Vệ tinh" },
            { key: "street", label: "Bản đồ" },
          ]}
        />
      </div>

      <div
        role="img"
        aria-label={`Vị trí lô ${plot.householdLabel} và ${others.length} lô của người bán khác`}
        className={cn(
          "relative z-0 w-full overflow-hidden rounded-md border border-border bg-surface-muted",
          heightClassName
        )}
      >
        <MapContainer
          center={center}
          zoom={pointZoom}
          scrollWheelZoom
          className="h-full w-full"
        >
          <TileLayer key={layer} url={tile.url} attribution={tile.attribution} />
          <FitView points={allPoints} pointZoom={pointZoom} />
          {others.map((other) =>
            renderShape(
              other,
              OTHER,
              `${other.householdLabel} · chồng ${other.overlapPercent.toLocaleString("vi-VN")} %`
            )
          )}
          {renderShape(plot, REVIEWED, plot.householdLabel)}
        </MapContainer>
      </div>

      {caption ? (
        <figcaption className="text-caption text-text-secondary">
          {caption}
        </figcaption>
      ) : (
        <figcaption className="flex flex-wrap gap-4 text-caption text-text-secondary">
          <span>
            <span
              className="mr-1 inline-block size-2.5 rounded-full"
              style={{ background: REVIEWED }}
            />
            Lô đang xem xét
          </span>
          <span>
            <span
              className="mr-1 inline-block size-2.5 rounded-full"
              style={{ background: OTHER }}
            />
            Lô của người bán khác
          </span>
        </figcaption>
      )}
    </figure>
  )
}
