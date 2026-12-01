import type { ReactNode } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Button, buttonVariants } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"

type ActionRowTone =
  | "info"
  | "success"
  | "locked"
  | "warning"
  | "danger"
  | "neutral"

type ActionRowDueTone = "default" | "warn" | "fail"

const dueToneClass: Record<ActionRowDueTone, string> = {
  default: "text-text-muted",
  warn: "text-warning font-semibold",
  fail: "text-danger font-semibold",
}

interface ActionRowProps {
  lead: ReactNode
  title: ReactNode
  meta?: ReactNode
  badge?: ReactNode
  tone?: ActionRowTone
  due?: ReactNode
  dueTone?: ActionRowDueTone
  cta: string
  ctaVariant?: "default" | "outline" | "destructive"
  to?: string
  onAction?: () => void
  /** Highlights the row with a 2 px action border when waiting on the viewer. */
  highlight?: boolean
  className?: string
}

function ActionRow({
  lead,
  title,
  meta,
  badge,
  tone = "neutral",
  due,
  dueTone = "default",
  cta,
  ctaVariant = "outline",
  to,
  onAction,
  highlight = false,
  className,
}: ActionRowProps) {
  const badgeNode =
    typeof badge === "string" ? (
      <StatusBadge variant={tone}>{badge}</StatusBadge>
    ) : (
      badge
    )

  return (
    <div
      data-slot="action-row"
      className={cn(
        "grid grid-cols-[40px_minmax(0,1fr)] items-start gap-x-4 gap-y-3 bg-surface px-5 py-4 lg:grid-cols-[40px_minmax(0,1fr)_168px] lg:items-center",
        highlight && "rounded-lg border-2 border-info",
        className
      )}
    >
      <div className="flex size-10 shrink-0 items-center justify-center rounded-md bg-surface-subtle text-text-secondary">
        {lead}
      </div>

      <div className="min-w-0 space-y-1">
        <div className="text-h3 font-bold text-text-primary">{title}</div>
        {badgeNode ? <div className="flex flex-wrap gap-2">{badgeNode}</div> : null}
        {meta ? (
          <div className="text-meta text-text-secondary">{meta}</div>
        ) : null}
        {due ? (
          <div className={cn("text-caption whitespace-nowrap", dueToneClass[dueTone])}>
            {due}
          </div>
        ) : null}
      </div>

      <div className="col-span-full lg:col-span-1">
        {to ? (
          <Link
            to={to}
            className={cn(
              buttonVariants({
                variant: ctaVariant,
                size: "default",
                fullWidth: true,
              }),
              "lg:w-42"
            )}
          >
            <span>{cta}</span>
          </Link>
        ) : (
          <Button
            type="button"
            variant={ctaVariant}
            fullWidth
            onClick={onAction}
            className="lg:w-42"
          >
            <span>{cta}</span>
          </Button>
        )}
      </div>
    </div>
  )
}

export { ActionRow }
export type { ActionRowDueTone, ActionRowProps, ActionRowTone }
