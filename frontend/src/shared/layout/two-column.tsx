import type { ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

interface TwoColumnProps {
  children: ReactNode
  aside: ReactNode
  /** Side column width in px on desktop (rule L-06: 340 app, 384 listing detail). */
  asideWidth?: 340 | 384
  /** Place the side column above the main column below lg. */
  asideFirstOnMobile?: boolean
  /** Keep the side column pinned while scrolling on desktop. */
  stickyAside?: boolean
  className?: string
}

function TwoColumn({
  children,
  aside,
  asideWidth = 340,
  asideFirstOnMobile = false,
  stickyAside = false,
  className,
}: TwoColumnProps) {
  return (
    <div
      data-slot="two-column"
      className={cn(
        "grid grid-cols-1 items-start gap-6",
        asideWidth === 384
          ? "lg:grid-cols-[minmax(0,1fr)_384px]"
          : "lg:grid-cols-[minmax(0,1fr)_340px]",
        className
      )}
    >
      <div className="min-w-0 space-y-6">{children}</div>
      <aside
        className={cn(
          "min-w-0 space-y-6",
          asideFirstOnMobile && "order-first lg:order-none",
          stickyAside && "lg:sticky lg:top-20"
        )}
      >
        {aside}
      </aside>
    </div>
  )
}

export { TwoColumn }
export type { TwoColumnProps }
