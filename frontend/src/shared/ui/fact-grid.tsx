import type { ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

type FactTone = "default" | "primary" | "ok" | "warn" | "fail"

const toneClass: Record<FactTone, string> = {
  default: "text-text-primary",
  primary: "text-primary",
  ok: "text-success",
  warn: "text-warning",
  fail: "text-danger",
}

const columnClass = {
  2: "sm:grid-cols-2",
  3: "sm:grid-cols-3",
  4: "sm:grid-cols-2 lg:grid-cols-4",
} as const

interface FactItem {
  key?: string
  label: string
  value: ReactNode
  note?: ReactNode
  /** Material Symbols ligature name. */
  icon?: string
  tone?: FactTone
  /** Takes the full row: always (long names, addresses) or only on phones (money). */
  wide?: boolean | "phone"
}

interface FactGridProps {
  items: FactItem[]
  /** Columns from `sm` up; phones always get two. */
  columns?: 2 | 3 | 4
  /** Larger values, for the headline numbers of a page. */
  emphasis?: "default" | "large"
  /** "plain" drops the border so the grid can sit inside a card (layout.md §3). */
  variant?: "card" | "plain"
  "aria-label"?: string
  className?: string
}

/** On phones a tile left alone in its last row takes the whole row. */
function lastTileIsAlone(items: FactItem[]) {
  let column = 0
  for (const item of items) column = item.wide ? 0 : (column + 1) % 2
  return column === 1
}

/** Short key facts as tiles: small label above, bold value below. Long prose belongs in KeyValueList. */
function FactGrid({
  items,
  columns = 4,
  emphasis = "default",
  variant = "card",
  className,
  ...props
}: FactGridProps) {
  const fillLastRow = lastTileIsAlone(items)

  return (
    <dl
      data-slot="fact-grid"
      className={cn(
        "grid grid-cols-2 gap-px overflow-hidden",
        variant === "card"
          ? "rounded-lg border border-border bg-surface"
          : "rounded-md bg-surface-subtle",
        columnClass[columns],
        className
      )}
      {...props}
    >
      {items.map((item, index) => (
        <div
          key={item.key ?? item.label}
          className={cn(
            // The outline draws the hairlines, so an empty last cell stays white.
            "relative min-w-0 p-4 outline outline-border-soft",
            item.icon && "pl-12",
            item.wide === true && "col-span-full",
            (item.wide === "phone" ||
              (fillLastRow && index === items.length - 1)) &&
              "max-sm:col-span-full"
          )}
        >
          {/* dt and dd must sit directly in this div, so the icon lives inside dt. */}
          <dt className="text-caption text-text-muted">
            {item.icon ? (
              <span
                className="ms absolute top-4 left-4 text-xl text-primary"
                aria-hidden="true"
              >
                {item.icon}
              </span>
            ) : null}
            {item.label}
          </dt>
          <dd
            className={cn(
              "break-words tabular-nums",
              emphasis === "large"
                ? "text-h3 font-bold"
                : "text-body-sm font-semibold",
              toneClass[item.tone ?? "default"]
            )}
          >
            {item.value}
          </dd>
          {item.note ? (
            <dd className="mt-0.5 text-caption text-text-secondary tabular-nums">
              {item.note}
            </dd>
          ) : null}
        </div>
      ))}
    </dl>
  )
}

export { FactGrid }
export type { FactGridProps, FactItem }
