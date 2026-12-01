import type { ReactNode } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { Button, buttonVariants } from "@/shared/ui/button"

type NextStepTone = "action" | "warn"

const toneStyle: Record<
  NextStepTone,
  { container: string; icon: string; ctaVariant: "default" | "outline" }
> = {
  action: {
    container: "border-info-border bg-info-tint text-info-strong",
    icon: "arrow_circle_right",
    ctaVariant: "default",
  },
  warn: {
    container: "border-warning-border bg-warning-tint text-warning-strong",
    icon: "warning",
    ctaVariant: "outline",
  },
}

interface NextStepProps {
  tone?: NextStepTone
  heading: ReactNode
  detail?: ReactNode
  cta: string
  to?: string
  onAction?: () => void
  className?: string
}

function NextStep({
  tone = "action",
  heading,
  detail,
  cta,
  to,
  onAction,
  className,
}: NextStepProps) {
  const style = toneStyle[tone]

  return (
    <section
      data-slot="next-step"
      aria-label="Bước tiếp theo"
      className={cn(
        "grid grid-cols-[24px_minmax(0,1fr)] items-start gap-x-3 gap-y-3 rounded-lg border p-5 sm:grid-cols-[24px_minmax(0,1fr)_auto] sm:items-center",
        style.container,
        className
      )}
    >
      <span className="ms text-2xl leading-none">{style.icon}</span>

      <div className="min-w-0 space-y-1">
        <div className="text-h3 font-bold">{heading}</div>
        {detail ? <p className="text-meta">{detail}</p> : null}
      </div>

      <div className="col-span-full sm:col-span-1">
        {to ? (
          <Link
            to={to}
            className={cn(
              buttonVariants({
                variant: style.ctaVariant,
                size: "lg",
                fullWidth: true,
              }),
              "sm:h-11 sm:w-auto"
            )}
          >
            <span>{cta}</span>
          </Link>
        ) : (
          <Button
            type="button"
            variant={style.ctaVariant}
            size="lg"
            fullWidth
            onClick={onAction}
            className="sm:h-11 sm:w-auto"
          >
            <span>{cta}</span>
          </Button>
        )}
      </div>
    </section>
  )
}

export { NextStep }
export type { NextStepProps, NextStepTone }
