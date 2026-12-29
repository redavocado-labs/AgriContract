import type { ComponentProps } from "react"

import { cn } from "@/shared/lib/utils"

interface TabItem {
  key: string
  label: string
}

interface TabsUnderlineProps extends Omit<ComponentProps<"div">, "children" | "onChange"> {
  tabs: TabItem[]
  value: string
  onChange?: (key: string) => void
  /** Cuộn ngang thay vì wrap — dùng khi nhiều tab không vừa 1 dòng trên mobile (brief Mobile §7). */
  scrollable?: boolean
}

function TabsUnderline({ tabs, value, onChange, scrollable, className, ...props }: TabsUnderlineProps) {
  return (
    <div
      data-slot="tabs-underline"
      role="tablist"
      className={cn(
        "flex gap-6 border-b border-border",
        scrollable && "no-scrollbar overflow-x-auto overflow-y-hidden",
        className
      )}
      {...props}
    >
      {tabs.map((tab) => {
        const isActive = tab.key === value

        return (
          <button
            key={tab.key}
            type="button"
            role="tab"
            aria-selected={isActive}
            onClick={() => onChange?.(tab.key)}
            className={cn(
              "inline-flex min-h-11 items-center border-b-2 text-sm transition-colors",
              scrollable && "shrink-0 whitespace-nowrap",
              isActive
                ? "border-primary font-medium text-primary"
                : "border-transparent text-text-secondary hover:text-text-primary"
            )}
          >
            {tab.label}
          </button>
        )
      })}
    </div>
  )
}

export { TabsUnderline }
export type { TabItem }
