import type { ReactNode } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Button } from "@/shared/ui/button"

interface AppTopBarProps {
  title?: ReactNode
  searchPlaceholder?: string
  reputationScore?: number
  hasUnreadNotifications?: boolean
  onNotificationClick?: () => void
  onMenuClick?: () => void
  menuOpen?: boolean
  accountSlot?: ReactNode
  className?: string
}

function AppTopBar({
  title,
  searchPlaceholder,
  reputationScore,
  hasUnreadNotifications = false,
  onNotificationClick,
  onMenuClick,
  menuOpen = false,
  accountSlot,
  className,
}: AppTopBarProps) {
  return (
    <header
      data-slot="app-top-bar"
      className={cn(
        "@container flex min-h-16 items-center justify-between gap-3 border-b border-border bg-surface px-4 py-2 @2xl:px-6",
        className
      )}
    >
      <div className="flex min-w-0 items-center gap-3">
        {onMenuClick ? (
          <Button
            type="button"
            variant="outline"
            aria-expanded={menuOpen}
            aria-label={menuOpen ? "Đóng menu" : "Mở menu"}
            onClick={onMenuClick}
            className="@5xl:hidden"
          >
            <span className="ms text-xl">{menuOpen ? "close" : "menu"}</span>
            <span>Menu</span>
          </Button>
        ) : null}

        {title ? (
          <div className="truncate text-h3 font-bold text-text-primary">
            {title}
          </div>
        ) : (
          <Link
            to="/"
            className="flex items-center gap-2 text-h3 font-bold text-primary whitespace-nowrap"
          >
            <span className="size-2.5 rounded-full bg-brand-cherry" />
            <span>AgriContract</span>
          </Link>
        )}

        {searchPlaceholder ? (
          <span className="hidden truncate text-meta text-text-muted md:inline">
            {searchPlaceholder}
          </span>
        ) : null}
      </div>

      <div className="flex shrink-0 items-center gap-3">
        {typeof reputationScore === "number" ? (
          <span className="hidden items-center gap-1 rounded-full bg-primary-tint px-2.5 py-1 text-caption font-semibold text-primary whitespace-nowrap tabular-nums sm:inline-flex">
            <span className="ms text-base">verified</span>
            <span>{`Uy tín ${reputationScore}/100`}</span>
          </span>
        ) : null}

        {onNotificationClick ? (
          <Button
            type="button"
            variant="ghost"
            size="icon"
            aria-label="Thông báo"
            onClick={onNotificationClick}
            className="relative"
          >
            <span className="ms text-xl">notifications</span>
            {hasUnreadNotifications ? (
              <span className="absolute top-2.5 right-2.5 size-2 rounded-full bg-danger" />
            ) : null}
          </Button>
        ) : null}

        {accountSlot}
      </div>
    </header>
  )
}

export { AppTopBar }
export type { AppTopBarProps }
