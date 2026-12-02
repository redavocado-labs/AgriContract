import { cn } from "@/shared/lib/utils"
import { MoneyDisplay } from "@/shared/ui/money-display"

interface PriceStripItem {
  id: string
  label: string
  priceVnd: string | number
  unit?: string
  deltaPercent?: number | null
}

interface PriceStripProps {
  items: PriceStripItem[]
  title?: string
  className?: string
}

function formatDelta(delta: number): string {
  const formatted = new Intl.NumberFormat("vi-VN", {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(Math.abs(delta))
  return `${delta >= 0 ? "+" : "−"}${formatted} %`
}

function PriceStrip({
  items,
  title = "Giá tham khảo hôm nay",
  className,
}: PriceStripProps) {
  if (items.length === 0) return null

  return (
    <section
      data-slot="price-strip"
      aria-label={title}
      className={cn(
        "rounded-lg border border-border bg-surface p-4",
        className
      )}
    >
      <div className="mb-3 text-micro font-semibold tracking-wider text-text-muted uppercase">
        {title}
      </div>
      <div
        tabIndex={0}
        aria-label={title}
        className="no-scrollbar flex gap-3 overflow-x-auto pb-1 focus-visible:outline-2 focus-visible:outline-ring"
      >
        {items.map((item) => (
          <div
            key={item.id}
            className="flex shrink-0 flex-col gap-1 rounded-sm border border-border-soft bg-surface-subtle px-4 py-3"
          >
            <span className="text-caption text-text-secondary whitespace-nowrap">
              {item.label}
            </span>
            <div className="flex items-baseline gap-2">
              <span className="text-h3 font-bold text-text-primary whitespace-nowrap tabular-nums">
                <MoneyDisplay amount={item.priceVnd} sign="neutral" />
              </span>
              {item.unit ? (
                <span className="text-caption text-text-muted whitespace-nowrap">
                  {item.unit}
                </span>
              ) : null}
            </div>
            {typeof item.deltaPercent === "number" ? (
              <span
                className={cn(
                  "text-caption font-semibold whitespace-nowrap tabular-nums",
                  item.deltaPercent >= 0 ? "text-success" : "text-danger"
                )}
              >
                {formatDelta(item.deltaPercent)}
              </span>
            ) : null}
          </div>
        ))}
      </div>
    </section>
  )
}

export { PriceStrip }
export type { PriceStripItem, PriceStripProps }
