import type { ComponentProps } from "react"

import { cn } from "@/shared/lib/utils"

interface SegmentedControlOption {
  key: string
  label: string
}

interface SegmentedControlProps extends Omit<ComponentProps<"div">, "children" | "onChange"> {
  options: SegmentedControlOption[]
  value: string
  onChange?: (key: string) => void
}

function SegmentedControl({ options, value, onChange, className, ...props }: SegmentedControlProps) {
  return (
    <div
      data-slot="segmented-control"
      role="tablist"
      className={cn("inline-flex max-w-full overflow-x-auto rounded-md border border-border p-1", className)}
      {...props}
    >
      {options.map((option) => {
        const isActive = option.key === value

        return (
          <button
            key={option.key}
            type="button"
            role="tab"
            aria-selected={isActive}
            onClick={() => onChange?.(option.key)}
            className={cn(
              "inline-flex min-h-11 shrink-0 items-center justify-center rounded-sm px-3.5 text-caption font-medium whitespace-nowrap transition-colors",
              isActive ? "bg-primary text-white" : "text-text-secondary hover:text-text-primary"
            )}
          >
            {option.label}
          </button>
        )
      })}
    </div>
  )
}

export { SegmentedControl }
export type { SegmentedControlOption }
