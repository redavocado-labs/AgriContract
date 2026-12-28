import type { ComponentProps } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Button, buttonVariants } from "@/shared/ui/button"

type EmptyStateVariant = "empty" | "error"

interface EmptyStateProps extends Omit<ComponentProps<"div">, "children"> {
  variant?: EmptyStateVariant
  /** Material Symbols ligature name — ghi đè icon mặc định theo variant. */
  icon?: string
  title: string
  description: string
  actionLabel?: string
  actionHref?: string
  onAction?: () => void
  /** Drop the border when the state sits inside a card (layout.md §3). */
  plain?: boolean
}

const variantConfig: Record<
  EmptyStateVariant,
  { icon: string; iconClassName: string; buttonVariant: "default" | "outline" }
> = {
  empty: { icon: "inbox", iconClassName: "text-text-muted", buttonVariant: "default" },
  error: { icon: "error", iconClassName: "text-danger", buttonVariant: "outline" },
}

function EmptyState({
  variant = "empty",
  icon,
  title,
  description,
  actionLabel,
  actionHref,
  onAction,
  plain = false,
  className,
  ...props
}: EmptyStateProps) {
  const config = variantConfig[variant]

  return (
    <div
      data-slot="empty-state"
      className={cn(
        "px-5 py-8 text-center",
        !plain && "rounded-md border-[0.5px] border-border bg-surface",
        className
      )}
      {...props}
    >
      <span
        aria-hidden="true"
        className={cn("ms mb-3 inline-block text-4xl", config.iconClassName)}
      >
        {icon ?? config.icon}
      </span>
      <div className="mb-1 text-body-sm font-medium text-text-primary">{title}</div>
      <div className="mb-4 text-caption text-text-secondary">{description}</div>
      {actionLabel && actionHref ? (
        <Link
          to={actionHref}
          className={buttonVariants({ variant: config.buttonVariant })}
        >
          {actionLabel}
        </Link>
      ) : actionLabel ? (
        <Button variant={config.buttonVariant} onClick={onAction}>
          {actionLabel}
        </Button>
      ) : null}
    </div>
  )
}

export { EmptyState }
export type { EmptyStateVariant }
