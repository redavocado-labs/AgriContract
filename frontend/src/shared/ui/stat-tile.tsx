import type { ComponentProps, ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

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
}

function StatTile({
  label,
  value,
  note,
  tone = "default",
  valueClassName,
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
        {value}
      </div>
      {note ? (
        <div className="mt-1 text-caption text-text-secondary">{note}</div>
      ) : null}
    </div>
  )
}

export { StatTile }
export type { StatTileProps, StatTileTone }
