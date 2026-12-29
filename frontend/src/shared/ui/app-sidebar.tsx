import type { ComponentProps } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Avatar } from "@/shared/ui/avatar"
import { useMenuGroups } from "@/shared/ui/use-menu-groups"

/** Longer menus start with only the current page's group open. */
const MAX_ITEMS_ALL_OPEN = 12

interface SidebarItem {
  key?: string
  label: string
  /** Material Symbols ligature name. */
  icon: string
  href?: string
  active?: boolean
  /** Số đếm chưa đọc hiển thị bên phải mục menu. */
  badge?: number
  /** Nhóm mục theo section (dùng cho Admin sidebar, phân nhóm). Bỏ trống = danh sách phẳng. */
  section?: string
}

interface AppSidebarProps extends Omit<ComponentProps<"nav">, "children"> {
  items: SidebarItem[]
  organizationName?: string
  consoleTheme?: boolean
}

function AppSidebar({
  items,
  organizationName,
  consoleTheme = false,
  className,
  ...props
}: AppSidebarProps) {
  const groups = useMenuGroups(
    items.find((item) => item.active)?.section,
    items.length <= MAX_ITEMS_ALL_OPEN
  )
  let lastSection: string | undefined

  return (
    <nav
      data-slot="app-sidebar"
      className={cn(
        "flex w-60 shrink-0 flex-col gap-1 rounded-md border border-border py-4",
        consoleTheme
          ? "bg-console-bg text-primary-foreground"
          : "bg-surface text-text-primary",
        className
      )}
      {...props}
    >
      {organizationName && (
        <div className="flex items-center gap-2.5 px-4 pb-3">
          <Avatar name={organizationName} size={32} />
          <p
            className={cn(
              "min-w-0 break-words text-meta font-semibold",
              consoleTheme ? "text-primary-foreground/80" : "text-text-secondary"
            )}
          >
            {organizationName}
          </p>
        </div>
      )}
      {items.map((item) => {
        const showSectionHeader =
          item.section !== undefined && item.section !== lastSection
        lastSection = item.section
        const open = item.section === undefined || groups.isOpen(item.section)
        if (!open && !showSectionHeader) return null

        const itemClass = cn(
          "flex min-h-11 items-center gap-2.5 border-l-2 px-4 py-2 text-meta transition-colors",
          consoleTheme
            ? item.active
              ? "border-primary-tint bg-primary text-primary-foreground font-semibold"
              : "border-transparent text-primary-foreground/85 hover:bg-primary-foreground/10"
            : item.active
              ? "border-primary bg-primary-tint font-semibold text-primary"
              : "border-transparent text-text-primary hover:bg-surface-muted"
        )

        const content = (
          <>
            <span className="ms text-xl" aria-hidden="true">
              {item.icon}
            </span>
            <span className="min-w-0 flex-1 truncate">{item.label}</span>
            {item.badge !== undefined && item.badge > 0 ? (
              <span className="ml-auto inline-flex min-w-5 items-center justify-center rounded-full bg-primary px-1.5 py-0.5 text-micro font-bold text-primary-foreground">
                {item.badge > 99 ? "99+" : item.badge}
              </span>
            ) : null}
          </>
        )

        const isInternalRoute =
          item.href !== undefined &&
          item.href.startsWith("/") &&
          !item.href.startsWith("//")

        return (
          <div key={item.key ?? item.label}>
            {showSectionHeader && item.section ? (
              <button
                type="button"
                aria-expanded={open}
                onClick={() => groups.toggle(item.section!)}
                className={cn(
                  "flex min-h-11 w-full items-center justify-between gap-2 px-4 text-left",
                  consoleTheme
                    ? "text-primary-foreground/80 hover:bg-primary-foreground/10"
                    : "text-text-secondary hover:bg-surface-muted"
                )}
              >
                {/* Uppercase stays on the label: it would break the icon ligature. */}
                <span className="text-micro font-semibold tracking-wider uppercase">
                  {item.section}
                </span>
                <span className="ms text-xl" aria-hidden="true">
                  {open ? "expand_less" : "expand_more"}
                </span>
              </button>
            ) : null}
            {!open ? null : isInternalRoute && item.href ? (
              <Link
                to={item.href}
                aria-current={item.active ? "page" : undefined}
                className={itemClass}
              >
                {content}
              </Link>
            ) : (
              <a
                href={item.href ?? "#"}
                aria-current={item.active ? "page" : undefined}
                className={itemClass}
              >
                {content}
              </a>
            )}
          </div>
        )
      })}
    </nav>
  )
}

export { AppSidebar }
export type { SidebarItem }
