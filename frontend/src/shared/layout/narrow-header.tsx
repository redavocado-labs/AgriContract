import { useState, type MouseEvent, type ReactNode } from "react"
import { Collapsible } from "@base-ui/react/collapsible"
import { Link } from "react-router-dom"

import { COLLAPSE_MOTION } from "@/shared/lib/motion"
import { BrandLogo } from "@/shared/ui/brand-logo"
import { Button } from "@/shared/ui/button"

interface NarrowHeaderProps {
  /** One short action beside the menu, e.g. "Đăng nhập". Hidden below 375 px, so list it in the menu too. */
  action?: ReactNode
  unreadCount?: number
  /** Menu content. Following any link inside closes the menu. */
  children: ReactNode
  className?: string
}

/** Phone and tablet header shared by public and app pages: logo, then a single "Menu". */
function NarrowHeader({
  action,
  unreadCount = 0,
  children,
  className,
}: NarrowHeaderProps) {
  const [menuOpen, setMenuOpen] = useState(false)
  const menuLabel = menuOpen ? "Đóng menu" : "Mở menu"

  function closeOnNavigate(event: MouseEvent<HTMLDivElement>) {
    if ((event.target as Element).closest("a")) setMenuOpen(false)
  }

  return (
    <Collapsible.Root
      open={menuOpen}
      onOpenChange={setMenuOpen}
      data-slot="narrow-header"
      className={className}
    >
      <div className="flex min-h-16 items-center justify-between gap-3 px-4 py-2 sm:px-6">
        <Link to="/" className="inline-flex shrink-0 items-center">
          <BrandLogo />
        </Link>
        <div className="flex shrink-0 items-center gap-2">
          {action ? <div className="hidden min-[375px]:block">{action}</div> : null}
          {/* The badge stays outside the button so its text does not clash with aria-label. */}
          <div className="relative">
            <Collapsible.Trigger
              render={<Button variant="outline" />}
              aria-label={
                unreadCount > 0
                  ? `${menuLabel} (${unreadCount} thông báo chưa đọc)`
                  : menuLabel
              }
            >
              <span className="ms text-xl" aria-hidden="true">
                {menuOpen ? "close" : "menu"}
              </span>
              <span>Menu</span>
            </Collapsible.Trigger>
            {unreadCount > 0 ? (
              <span
                aria-hidden="true"
                className="pointer-events-none absolute -top-2 -right-2 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-danger px-1.5 text-micro leading-none font-bold text-primary-foreground ring-2 ring-surface"
              >
                {unreadCount > 99 ? "99+" : unreadCount}
              </span>
            ) : null}
          </div>
        </div>
      </div>
      <Collapsible.Panel className={COLLAPSE_MOTION}>
        <div
          onClick={closeOnNavigate}
          className="max-h-[calc(100dvh-4rem)] overflow-y-auto border-t border-border-soft bg-surface px-4 py-3"
        >
          {children}
        </div>
      </Collapsible.Panel>
    </Collapsible.Root>
  )
}

export { NarrowHeader }
