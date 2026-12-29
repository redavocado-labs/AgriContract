import { useLayoutEffect, useRef, type ComponentProps } from "react"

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
  const underline = useRef<HTMLSpanElement>(null)
  const previous = useRef<{ left: number; width: number } | null>(null)

  // The line lives in the active tab; when that changes it slides over from the old one.
  useLayoutEffect(() => {
    const line = underline.current
    const tab = line?.parentElement
    if (!line || !tab) return
    const from = previous.current
    const to = { left: tab.offsetLeft, width: tab.offsetWidth }
    previous.current = to
    if (!from || !to.width || from.left === to.left || !line.animate) return
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return
    line.animate(
      [
        {
          transform: `translateX(${from.left - to.left}px) scaleX(${from.width / to.width})`,
        },
        { transform: "none" },
      ],
      { duration: 280, easing: "cubic-bezier(0.22, 1, 0.36, 1)" }
    )
  }, [value])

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
              "relative inline-flex min-h-11 items-center text-sm transition-colors",
              scrollable && "shrink-0 whitespace-nowrap",
              isActive
                ? "font-medium text-primary"
                : "text-text-secondary hover:text-text-primary"
            )}
          >
            {tab.label}
            {isActive ? (
              <span
                ref={underline}
                aria-hidden="true"
                className="absolute inset-x-0 bottom-0 h-0.5 origin-left bg-primary"
              />
            ) : null}
          </button>
        )
      })}
    </div>
  )
}

export { TabsUnderline }
export type { TabItem }
