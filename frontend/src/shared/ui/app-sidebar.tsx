import type { ComponentProps } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Avatar } from "@/shared/ui/avatar"

interface SidebarItem {
  key?: string
  label: string
  /** Material Symbols ligature name. */
  icon: string
  href?: string
  active?: boolean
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
            <span className="ms text-xl">{item.icon}</span>
            <span>{item.label}</span>
          </>
        )

        const isInternalRoute =
          item.href !== undefined &&
          item.href.startsWith("/") &&
          !item.href.startsWith("//")

        return (
          <div key={item.key ?? item.label}>
            {showSectionHeader ? (
              <div
                className={cn(
                  "px-4 pt-3 pb-1.5 text-micro font-semibold tracking-wider uppercase",
                  consoleTheme ? "text-primary-foreground/60" : "text-text-muted"
                )}
              >
                {item.section}
              </div>
            ) : null}
            {isInternalRoute && item.href ? (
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
