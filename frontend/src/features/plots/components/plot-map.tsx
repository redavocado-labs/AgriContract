import type { PlotGeometryView } from "../api/plot-reviews"

const REVIEWED = "var(--color-warning)"
const OTHER = "var(--color-info)"
const SIZE = 320
const PAD = 16
const EARTH_RADIUS_M = 6_378_137

type Other = PlotGeometryView & { overlapPercent: number }

function rings(plot: PlotGeometryView): [number, number][][] {
  const g = plot.geometry
  return g.type === "Point" ? [[g.coordinates]] : g.coordinates
}

/**
 * UC12: the reviewed plot and the other sellers' plots it overlaps, drawn to scale on one plane (long-lat GeoJSON,
 * RFC 7946, longitude scaled by cos(latitude)). No base map: what the Operator checks is how the shapes overlap, and
 * this needs no map library or third-party tiles.
 */
export default function PlotMap({ plot, others }: { plot: PlotGeometryView; others: Other[] }) {
  const all = [plot, ...others].flatMap(rings).flat()
  const lats = all.map(([, lat]) => lat)
  const lngs = all.map(([lng]) => lng)
  const midLat = (Math.min(...lats) + Math.max(...lats)) / 2
  const kx = Math.cos((midLat * Math.PI) / 180)
  const minX = Math.min(...lngs) * kx
  const maxY = Math.max(...lats)
  const spanX = Math.max(...lngs) * kx - minX
  const spanY = maxY - Math.min(...lats)
  // a lone point or two pins on one spot still get a visible frame of about 50 m
  const span = Math.max(spanX, spanY, (50 / EARTH_RADIUS_M) * (180 / Math.PI))
  const scale = (SIZE - 2 * PAD) / span
  const offsetX = (SIZE - 2 * PAD - spanX * scale) / 2
  const offsetY = (SIZE - 2 * PAD - spanY * scale) / 2
  const xy = ([lng, lat]: [number, number]) =>
    [PAD + offsetX + (lng * kx - minX) * scale, PAD + offsetY + (maxY - lat) * scale] as const
  const metres = Math.round((span * Math.PI * EARTH_RADIUS_M) / 180)

  function shape(p: PlotGeometryView, color: string, label: string) {
    const g = p.geometry
    if (g.type === "Point") {
      const [x, y] = xy(g.coordinates)
      return (
        <circle key={p.registryEntryId} cx={x} cy={y} r={7} fill={color} fillOpacity={0.3} stroke={color} strokeWidth={2}>
          <title>{label}</title>
        </circle>
      )
    }
    const d = g.coordinates
      .map((ring) => ring.map((c, i) => `${i ? "L" : "M"}${xy(c).join(" ")}`).join(" ") + " Z")
      .join(" ")
    return (
      <path key={p.registryEntryId} d={d} fill={color} fillOpacity={0.25} fillRule="evenodd" stroke={color} strokeWidth={2}>
        <title>{label}</title>
      </path>
    )
  }

  return (
    <figure className="space-y-2">
      <svg
        viewBox={`0 0 ${SIZE} ${SIZE}`}
        role="img"
        aria-label={`Vị trí lô ${plot.householdLabel} và ${others.length} lô của người bán khác`}
        className="h-80 w-full rounded-md border border-border bg-surface-muted"
      >
        {others.map((other) => shape(other, OTHER, `${other.householdLabel} · chồng ${other.overlapPercent}%`))}
        {shape(plot, REVIEWED, plot.householdLabel)}
      </svg>
      <figcaption className="flex flex-wrap gap-4 text-caption text-text-secondary">
        <span><span className="mr-1 inline-block size-2.5 rounded-full" style={{ background: REVIEWED }} />Lô đang xem xét</span>
        <span><span className="mr-1 inline-block size-2.5 rounded-full" style={{ background: OTHER }} />Lô của người bán khác</span>
        <span>Khung hình rộng khoảng {metres.toLocaleString("vi-VN")} m</span>
      </figcaption>
    </figure>
  )
}
