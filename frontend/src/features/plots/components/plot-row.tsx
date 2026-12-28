import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { StatusBadge } from "@/shared/ui/status-badge"

type PlotEudrStatus = "PASS" | "VERIFYING" | "NOT_PASS" | "INCONCLUSIVE"

const plotEudrMeta: Record<
  PlotEudrStatus,
  { label: string; variant: "success" | "warning" | "danger" | "neutral" }
> = {
  PASS: { label: "Đạt sàng lọc rừng", variant: "success" },
  VERIFYING: { label: "Đang xác minh biến động", variant: "warning" },
  NOT_PASS: { label: "Chưa đạt sàng lọc EUDR", variant: "danger" },
  INCONCLUSIVE: { label: "Chưa đủ dữ liệu", variant: "neutral" },
}

interface PlotRowLabel {
  label: string
  variant: "success" | "warning" | "danger" | "neutral" | "info"
}

/** Only the forest-risk result is a badge; the other facts are caption text, coloured when they need action. */
const labelTone: Record<PlotRowLabel["variant"], string> = {
  success: "text-text-secondary",
  neutral: "text-text-secondary",
  info: "text-text-secondary",
  warning: "font-semibold text-warning",
  danger: "font-semibold text-danger",
}

interface PlotRowProps {
  name: string
  province: string
  areaHectares?: number | null
  eudrStatus: PlotEudrStatus
  sourceLabel?: string
  /** issue 765: further facts under the plot name (verification level, extract, field photo, review). */
  labels?: PlotRowLabel[]
  to?: string
  onSelect?: () => void
  className?: string
}

function formatArea(ha: number): string {
  return `${new Intl.NumberFormat("vi-VN", {
    minimumFractionDigits: 1,
    maximumFractionDigits: 2,
  }).format(ha)} ha`
}

function PlotRow({
  name,
  province,
  areaHectares,
  eudrStatus,
  sourceLabel,
  labels,
  to,
  onSelect,
  className,
}: PlotRowProps) {
  const badge = plotEudrMeta[eudrStatus]
  const metaParts = [
    province,
    areaHectares != null ? formatArea(areaHectares) : null,
    sourceLabel ?? null,
  ].filter(Boolean)

  const content = (
    <>
      <div className="min-w-0 space-y-1">
        <div className="text-h3 font-bold text-text-primary">{name}</div>
        <div className="text-meta text-text-secondary">
          {metaParts.join(" · ")}
        </div>
        {labels && labels.length > 0 ? (
          <div className="flex flex-wrap gap-x-4 gap-y-0.5 text-caption">
            {labels.map((item) => (
              <span key={item.label} className={labelTone[item.variant]}>
                {item.label}
              </span>
            ))}
          </div>
        ) : null}
      </div>

      <div className="flex flex-wrap items-center gap-2 lg:justify-end">
        <StatusBadge variant={badge.variant}>{badge.label}</StatusBadge>
      </div>

      <span
        className="ms hidden text-xl text-text-muted lg:inline"
        aria-hidden="true"
      >
        chevron_right
      </span>
    </>
  )

  const baseClass = cn(
    "grid w-full grid-cols-1 items-center gap-2 px-5 py-4 text-left transition-colors lg:grid-cols-[minmax(0,1fr)_auto_20px] lg:gap-4",
    (to || onSelect) && "hover:bg-surface-subtle",
    className
  )

  if (to) {
    return (
      <Link data-slot="plot-row" to={to} className={baseClass}>
        {content}
      </Link>
    )
  }

  if (onSelect) {
    return (
      <button
        type="button"
        data-slot="plot-row"
        onClick={onSelect}
        className={baseClass}
      >
        {content}
      </button>
    )
  }

  return (
    <div data-slot="plot-row" className={baseClass}>
      {content}
    </div>
  )
}

export { PlotRow }
export type { PlotEudrStatus, PlotRowLabel, PlotRowProps }
