import type { ComponentProps, ReactNode } from "react"

import { cn } from "@/shared/lib/utils"
import { Skeleton } from "@/shared/ui/skeleton"

type StatTileTone = "default" | "primary" | "ok" | "locked" | "warn" | "fail"

const toneClass: Record<StatTileTone, string> = {
  default: "text-text-primary",
  primary: "text-primary",
  ok: "text-success",
  locked: "text-locked",
  warn: "text-warning",
  fail: "text-danger",
}

interface StatTileProps extends Omit<ComponentProps<"div">, "children"> {
  label: string
  value: ReactNode
  note?: ReactNode
  tone?: StatTileTone
  valueClassName?: string
  /** Hides the value and note until the data is known, so a missing number never reads as 0. */
  loading?: boolean
}

function StatTile({
  label,
  value,
  note,
  tone = "default",
  valueClassName,
  loading = false,
  className,
  ...props
}: StatTileProps) {
  return (
    <div
      data-slot="stat-tile"
      className={cn(
        "rounded-lg border border-border bg-surface p-5",
        className
      )}
      {...props}
    >
      <div className="mb-2 text-caption text-text-muted">{label}</div>
      <div
        className={cn(
          "text-money font-bold whitespace-nowrap tabular-nums",
          toneClass[tone],
          valueClassName
        )}
      >
        {loading ? <Skeleton className="my-1 h-6 w-12" /> : value}
      </div>
      {note ? (
        <div className="mt-1 text-caption text-text-secondary">
          {loading ? <Skeleton className="my-1 h-3 w-4/5" /> : note}
        </div>
      ) : null}
    </div>
  )
}

export { StatTile }
export type { StatTileProps, StatTileTone }
