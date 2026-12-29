import type { ReactNode } from "react"
import { Link, useLocation } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { BrandLogo } from "@/shared/ui/brand-logo"
import { NarrowHeader } from "./narrow-header"

interface SiteHeaderLink {
  label: string
  to: string
}

const DEFAULT_PUBLIC_LINKS: SiteHeaderLink[] = [
  { label: "Sàn nguồn hàng", to: "/listings" },
  { label: "Bảng giá tham khảo", to: "/prices" },
  { label: "Cách hoạt động", to: "/how-it-works" },
  { label: "Về ký quỹ", to: "/escrow" },
]

interface SiteHeaderMenuItem {
  key: string
  label: string
  icon?: string
  badge?: number
  danger?: boolean
  /** Links close the menu; items without `to` run `onSelect` and keep it open. */
  to?: string
  onSelect?: () => void
}

interface SiteHeaderMenuSection {
  title?: string
  items: SiteHeaderMenuItem[]
  error?: string
}

interface SiteHeaderProps {
  links?: SiteHeaderLink[]
  /** Account area of the wide header (`@5xl` and up). */
  accountSlot?: ReactNode
  /** One short action beside "Menu" in the narrow header. */
  narrowAction?: ReactNode
  /** Account items listed under the public links in the narrow "Menu", so phones get a single menu. */
  menuSection?: SiteHeaderMenuSection
  /** Unread count shown on the narrow "Menu" button. */
  unreadCount?: number
  className?: string
}

function SiteHeader({
  links = DEFAULT_PUBLIC_LINKS,
  accountSlot,
  narrowAction,
  menuSection,
  unreadCount = 0,
  className,
}: SiteHeaderProps) {
  const { pathname } = useLocation()

  return (
    <header
      data-slot="site-header"
      className={cn(
        "@container sticky top-0 z-20 border-b border-border bg-surface",
        className
      )}
    >
      <div className="mx-auto hidden min-h-16 w-full max-w-(--container-public) items-center justify-between gap-4 px-6 @5xl:flex">
        <div className="flex min-w-0 items-center gap-6">
          <Link to="/" className="inline-flex shrink-0 items-center">
            <BrandLogo />
          </Link>

          <nav
            aria-label="Điều hướng chính"
            className="flex items-center gap-6 text-meta text-text-secondary"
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

        <div className="flex shrink-0 items-center gap-2">
          {accountSlot}
        </div>
      </div>

      <NarrowHeader
        action={narrowAction}
        unreadCount={unreadCount}
        className="@5xl:hidden"
      >
        <nav aria-label="Điều hướng di động">
          <div className="flex flex-col gap-1">
            {links.map((link) => {
              const isActive =
                pathname === link.to || pathname.startsWith(`${link.to}/`)
              return (
                <Link
                  key={link.to}
                  to={link.to}
                  aria-current={isActive ? "page" : undefined}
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
          {menuSection ? (
            <MenuSection section={menuSection} />
          ) : null}
        </nav>
      </NarrowHeader>
    </header>
  )
}

function MenuSection({ section }: { section: SiteHeaderMenuSection }) {
  return (
    <div className="mt-3 flex flex-col gap-1 border-t border-border-soft pt-3">
      {section.title ? (
        <p className="truncate px-3 py-1 text-meta font-semibold text-text-secondary">
          {section.title}
        </p>
      ) : null}
      {section.items.map((item) => {
        const className = cn(
          "flex min-h-11 w-full items-center gap-2.5 rounded-md px-3 text-left text-body-sm hover:bg-surface-muted",
          item.danger ? "text-danger" : "text-text-primary"
        )
        const content = (
          <>
            {item.icon ? (
              <span className="ms text-xl" aria-hidden="true">{item.icon}</span>
            ) : null}
            <span className="flex-1">{item.label}</span>
            {item.badge ? (
              <span className="inline-flex min-w-5 items-center justify-center rounded-full bg-danger px-1.5 py-0.5 text-micro font-bold text-primary-foreground">
                {item.badge > 99 ? "99+" : item.badge}
              </span>
            ) : null}
          </>
        )
        return item.to ? (
          <Link key={item.key} to={item.to} className={className}>
            {content}
          </Link>
        ) : (
          <button key={item.key} type="button" onClick={item.onSelect} className={className}>
            {content}
          </button>
        )
      })}
      {section.error ? (
        <p role="alert" className="px-3 text-caption text-danger">
          {section.error}
        </p>
      ) : null}
    </div>
  )
}

export { DEFAULT_PUBLIC_LINKS, SiteHeader }
export type {
  SiteHeaderLink,
  SiteHeaderMenuItem,
  SiteHeaderMenuSection,
  SiteHeaderProps,
}
