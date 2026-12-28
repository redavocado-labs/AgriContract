import { Fragment, type ReactNode } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"

interface PageHeaderCrumb {
  label: string
  to?: string
  mono?: boolean
}

interface PageHeaderProps {
  crumbs?: PageHeaderCrumb[]
  badges?: ReactNode[]
  title: ReactNode
  subtitle?: ReactNode
  /** One primary action button (rule P-04). Drops below and goes full width on phones. */
  action?: ReactNode
  /** Secondary/dangerous actions in a "Thêm" DropdownMenu (rule P-03). */
  menu?: ReactNode
  /** Several buttons in `action`: keep them under the title until 1280px so the title is not squeezed. */
  wideAction?: boolean
  className?: string
}

function PageHeader({
  crumbs,
  badges,
  title,
  subtitle,
  action,
  menu,
  wideAction = false,
  className,
}: PageHeaderProps) {
  return (
    <header
      data-slot="page-header"
      className={cn("space-y-3", className)}
    >
      {crumbs && crumbs.length > 0 ? (
        <nav
          aria-label="Breadcrumb"
          className="flex flex-wrap items-center text-meta text-text-secondary"
        >
          {crumbs.map((crumb, index) => (
            <Fragment key={`${crumb.label}-${index}`}>
              {index > 0 ? (
                <span className="mx-2 text-border-strong">/</span>
              ) : null}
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

      <div className={cn(
          "flex flex-col gap-4",
          wideAction
            ? "xl:flex-row xl:items-start xl:justify-between"
            : "sm:flex-row sm:items-start sm:justify-between"
        )}>
        <div className="min-w-0 space-y-2">
          {badges && badges.length > 0 ? (
            <div className="flex flex-wrap items-center gap-2">
              {badges.map((badge, index) => (
                <Fragment key={index}>{badge}</Fragment>
              ))}
            </div>
          ) : null}

          <h1 className="text-h1 font-bold text-text-primary">{title}</h1>

          {subtitle ? (
            <p className="text-body-sm text-text-secondary">{subtitle}</p>
          ) : null}
        </div>

        {action || menu ? (
          <div className="flex w-full shrink-0 flex-col gap-2 sm:w-auto sm:flex-row sm:items-center">
            {action ? (
              <div className="w-full sm:w-auto [&>a]:w-full [&>button]:w-full sm:[&>a]:w-auto sm:[&>button]:w-auto">
                {action}
              </div>
            ) : null}
            {menu ? <div className="self-end sm:self-auto">{menu}</div> : null}
          </div>
        ) : null}
      </div>
    </header>
  )
}

export { PageHeader }
export type { PageHeaderCrumb, PageHeaderProps }
