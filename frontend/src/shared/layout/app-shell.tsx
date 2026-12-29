import { Fragment, type ReactNode } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { AppSidebar, type SidebarItem } from "@/shared/ui/app-sidebar"
import { BrandLogo } from "@/shared/ui/brand-logo"
import { NarrowHeader } from "./narrow-header"

interface ShellCrumb {
  label: string
  to?: string
  mono?: boolean
}

interface AppShellProps {
  items: SidebarItem[]
  organizationName?: string
  /** Logout or similar: foot of the side menu, end of the phone menu. */
  accountSlot?: ReactNode
  unreadCount?: number
  title?: ReactNode
  crumbs?: ShellCrumb[]
  aside?: ReactNode
  /** Use dark console sidebar for internal areas (/operations, /disputes, /admin). */
  consoleTheme?: boolean
  children: ReactNode
  className?: string
}

function AppShell({
  items,
  organizationName,
  accountSlot,
  unreadCount,
  title,
  crumbs,
  aside,
  consoleTheme = false,
  children,
  className,
}: AppShellProps) {
  return (
    <div
      data-slot="app-shell"
      className={cn(
        "flex min-h-screen flex-col bg-page-bg lg:grid lg:grid-cols-[264px_minmax(0,1fr)]",
        className
      )}
    >
      {/* Phones and tablets: same header as the public pages */}
      <header className="sticky top-0 z-20 border-b border-border bg-surface lg:hidden">
        <NarrowHeader unreadCount={unreadCount}>
          <AppSidebar
            items={items}
            organizationName={organizationName}
            consoleTheme={consoleTheme}
            className="w-full border-0"
          />
          {accountSlot ? (
            <div className="mt-3 border-t border-border-soft pt-3">{accountSlot}</div>
          ) : null}
        </NarrowHeader>
      </header>

      {/* Desktop left menu (264 px) */}
      <aside
        className={cn(
          "hidden border-r border-border lg:flex lg:flex-col lg:justify-between",
          consoleTheme ? "bg-console-bg text-primary-foreground" : "bg-surface"
        )}
      >
        <div className="sticky top-0 flex h-screen flex-col">
          <div className="flex min-h-16 items-center border-b border-border-soft px-5 py-3">
            <Link to="/" className="inline-flex items-center">
              <BrandLogo inverted={consoleTheme} showTagline />
            </Link>
          </div>
          <AppSidebar
            items={items}
            organizationName={organizationName}
            consoleTheme={consoleTheme}
            className="min-h-0 w-full flex-1 overflow-y-auto rounded-none border-0 bg-transparent"
          />
          {accountSlot ? (
            <div className="border-t border-border-soft p-4">{accountSlot}</div>
          ) : null}
        </div>
      </aside>

      {/* Main content area */}
      <div className="min-w-0 flex-1 px-4 pt-5 pb-12 lg:p-8 lg:pb-16">
        <main className="animate-page-in mx-auto w-full max-w-(--container-app) space-y-6">
          {crumbs && crumbs.length > 0 ? (
            <nav
              aria-label="Breadcrumb"
              className="flex flex-wrap items-center text-meta text-text-secondary"
            >
              {crumbs.map((crumb, index) => (
                <Fragment key={`${crumb.label}-${index}`}>
                  {index > 0 && (
                    <span className="mx-2 text-border-strong">/</span>
                  )}
                  {crumb.to ? (
                    <Link
                      to={crumb.to}
                      className={
                        crumb.mono
                          ? "font-mono text-text-primary hover:text-primary"
                          : "text-primary hover:underline"
                      }
                    >
                      {crumb.label}
                    </Link>
                  ) : (
                    <span
                      className={
                        crumb.mono
                          ? "font-mono font-semibold text-text-primary"
                          : "font-semibold text-text-primary"
                      }
                    >
                      {crumb.label}
                    </span>
                  )}
                </Fragment>
              ))}
            </nav>
          ) : null}

          {title !== undefined ? (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h1 className="text-h1 font-bold text-text-primary">{title}</h1>
              {aside}
            </div>
          ) : null}

          {children}
        </main>
      </div>
    </div>
  )
}

export { AppShell }
export type { AppShellProps, ShellCrumb }
