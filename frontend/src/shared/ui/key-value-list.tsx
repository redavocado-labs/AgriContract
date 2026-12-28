import type { ComponentProps, ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

type KeyValueTone = "default" | "primary" | "ok" | "locked" | "warn" | "fail"

const toneClass: Record<KeyValueTone, string> = {
  default: "text-text-primary",
  primary: "text-primary font-semibold",
  ok: "text-success font-semibold",
  locked: "text-locked font-semibold",
  warn: "text-warning font-semibold",
  fail: "text-danger font-semibold",
}

interface KeyValueItem {
  key?: string
  label: string
  value: ReactNode
  tone?: KeyValueTone
  /** Stack label over value on narrow viewports (default true per rule L-05). */
  stackOnNarrow?: boolean
  /** Allow long text values (e.g. addresses/hashes) to wrap. */
  wrapValue?: boolean
}

interface KeyValueListProps extends Omit<ComponentProps<"div">, "children"> {
  items: KeyValueItem[]
  /** Use "stacked" when values are multi-word prose sentences so labels never collide. */
  layout?: "inline" | "stacked"
  /**
   * "card" draws its own border (standalone use). "plain" drops border and
   * padding so the list can sit inside an existing card (layout.md §3: never
   * nest a card inside a card).
   */
  variant?: "card" | "plain"
}

function KeyValueList({
  items,
  layout = "inline",
  variant = "card",
  className,
  ...props
}: KeyValueListProps) {
  return (
    <div
      data-slot="key-value-list"
      className={cn(
        variant === "card" && "rounded-lg border border-border bg-surface px-5 py-2",
        className
      )}
      {...props}
    >
      {items.map((item, index) => {
        const isStacked = layout === "stacked"
        const stack = item.stackOnNarrow ?? true
        return (
          <div
            key={item.key ?? item.label}
            className={cn(
              "grid gap-x-4 gap-y-1 py-3 text-meta",
              isStacked
                ? "grid-cols-1"
                : item.wrapValue
                  ? // Long values wrap inside the value column; the label keeps its one line.
                    stack
                    ? "grid-cols-1 sm:grid-cols-[max-content_minmax(0,1fr)] sm:items-baseline"
                    : "grid-cols-[max-content_minmax(0,1fr)] items-baseline"
                  : stack
                    ? "grid-cols-1 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-baseline"
                    : "grid-cols-[minmax(0,1fr)_auto] items-baseline",
              index < items.length - 1 && "border-b border-border-soft"
            )}
          >
            <span
              className={cn(
                "min-w-0 text-text-secondary",
                isStacked && "text-caption font-medium"
              )}
            >
              {item.label}
            </span>
            <span
              className={cn(
                "min-w-0 tabular-nums",
                isStacked || item.wrapValue
                  ? "break-words"
                  : "whitespace-nowrap",
                !isStacked && (stack ? "sm:text-right" : "text-right"),
                toneClass[item.tone ?? "default"]
              )}
            >
              {item.value}
            </span>
          </div>
        )
      })}
    </div>
  )
}

export { KeyValueList }
export type { KeyValueItem, KeyValueListProps, KeyValueTone }
