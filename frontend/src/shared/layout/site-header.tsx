import { useState, type ReactNode } from "react"
import { Link, useLocation } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Button } from "@/shared/ui/button"

interface SiteHeaderLink {
  label: string
  to: string
}

const DEFAULT_PUBLIC_LINKS: SiteHeaderLink[] = [
  { label: "Sàn nguồn hàng", to: "/listing" },
  { label: "Bảng giá tham khảo", to: "/prices" },
  { label: "Cách hoạt động", to: "/how-it-works" },
  { label: "Về ký quỹ", to: "/escrow" },
]

interface SiteHeaderProps {
  links?: SiteHeaderLink[]
  accountSlot?: ReactNode
  className?: string
}

function SiteHeader({
  links = DEFAULT_PUBLIC_LINKS,
  accountSlot,
  className,
}: SiteHeaderProps) {
  const { pathname } = useLocation()
  const [menuOpen, setMenuOpen] = useState(false)

  return (
    <header
      data-slot="site-header"
      className={cn(
        "@container sticky top-0 z-20 border-b border-border bg-surface",
        className
      )}
    >
      <div className="mx-auto flex min-h-16 w-full max-w-(--container-public) items-center justify-between gap-4 px-4 @sm:px-6">
        <div className="flex items-center gap-6">
          <Link
            to="/"
            className="flex items-center gap-2 text-h2 font-bold text-primary whitespace-nowrap"
          >
            <span className="size-2.5 rounded-full bg-brand-cherry" />
            <span>AgriContract</span>
          </Link>

          <nav
            aria-label="Điều hướng chính"
            className="hidden items-center gap-6 text-meta text-text-secondary @3xl:flex"
          >
            {links.map((link) => {
              const isActive =
                pathname === link.to || pathname.startsWith(`${link.to}/`)
              return (
                <Link
                  key={link.to}
                  to={link.to}
                  aria-current={isActive ? "page" : undefined}
                  className={cn(
                    "whitespace-nowrap transition-colors hover:text-text-primary",
                    isActive && "font-semibold text-primary"
                  )}
                >
                  {link.label}
                </Link>
              )
            })}
          </nav>
        </div>

        <div className="flex items-center gap-2">
          {accountSlot}
          <Button
            type="button"
            variant="outline"
            aria-expanded={menuOpen}
            aria-label={menuOpen ? "Đóng menu" : "Mở menu"}
            onClick={() => setMenuOpen((open) => !open)}
            className="@3xl:hidden"
          >
            <span className="ms text-xl">{menuOpen ? "close" : "menu"}</span>
            <span>Menu</span>
          </Button>
        </div>
      </div>

      {menuOpen ? (
        <nav
          aria-label="Điều hướng di động"
          className="border-t border-border-soft bg-surface px-4 py-3 @3xl:hidden"
        >
          <div className="flex flex-col gap-1">
            {links.map((link) => {
              const isActive =
                pathname === link.to || pathname.startsWith(`${link.to}/`)
              return (
                <Link
                  key={link.to}
                  to={link.to}
                  aria-current={isActive ? "page" : undefined}
                  onClick={() => setMenuOpen(false)}
                  className={cn(
                    "flex min-h-11 items-center rounded-md px-3 text-body-sm",
                    isActive
                      ? "bg-primary-tint font-semibold text-primary"
                      : "text-text-primary hover:bg-surface-muted"
                  )}
                >
                  {link.label}
                </Link>
              )
            })}
          </div>
        </nav>
      ) : null}
    </header>
  )
}

export { DEFAULT_PUBLIC_LINKS, SiteHeader }
export type { SiteHeaderLink, SiteHeaderProps }
