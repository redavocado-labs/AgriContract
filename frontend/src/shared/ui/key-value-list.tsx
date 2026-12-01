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
}

function KeyValueList({ items, className, ...props }: KeyValueListProps) {
  return (
    <div
      data-slot="key-value-list"
      className={cn(
        "rounded-lg border border-border bg-surface px-5 py-2",
        className
      )}
      {...props}
    >
      {items.map((item, index) => {
        const stack = item.stackOnNarrow ?? true
        return (
          <div
            key={item.key ?? item.label}
            className={cn(
              "grid gap-x-4 gap-y-1 py-3 text-meta",
              stack
                ? "grid-cols-1 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-baseline"
                : "grid-cols-[minmax(0,1fr)_auto] items-baseline",
              index < items.length - 1 && "border-b border-border-soft"
            )}
          >
            <span className="min-w-0 text-text-secondary">{item.label}</span>
            <span
              className={cn(
                "min-w-0 tabular-nums",
                item.wrapValue
                  ? "break-words"
                  : "whitespace-nowrap",
                stack ? "sm:text-right" : "text-right",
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
