import { Fragment } from "react"

import { cn } from "@/shared/lib/utils"

type StepperStep = string | { label: string; when?: string }

interface StepperProps {
  steps: StepperStep[]
  /** 1-indexed active step. Supports `current` (G3 target) or `currentStep` (legacy). */
  current?: number
  currentStep?: number
  /** `auto` renders vertical below lg and horizontal at lg (layout.md §4). */
  orientation?: "auto" | "horizontal" | "vertical"
  currentBadgeLabel?: string
  className?: string
}

function normalizeStep(step: StepperStep): { label: string; when?: string } {
  return typeof step === "string" ? { label: step } : step
}

function HorizontalSteps({
  steps,
  activeStep,
  className,
}: {
  steps: { label: string; when?: string }[]
  activeStep: number
  className?: string
}) {
  return (
    <div className={cn("flex items-start", className)}>
      {steps.map((step, index) => {
        const stepNumber = index + 1
        const isDone = stepNumber < activeStep
        const isCurrent = stepNumber === activeStep
        const isReached = stepNumber <= activeStep
        const isLast = stepNumber === steps.length

        return (
          <Fragment key={`${step.label}-${stepNumber}`}>
            <div className="flex flex-col items-center gap-1.5">
              <div
                aria-current={isCurrent ? "step" : undefined}
                className={cn(
                  "flex size-7 items-center justify-center rounded-full text-caption font-semibold tabular-nums",
                  isDone
                    ? "bg-primary text-primary-foreground"
                    : isCurrent
                      ? "border-2 border-primary bg-surface text-primary"
                      : "border border-border-strong bg-surface text-text-muted"
                )}
              >
                {isDone ? <span className="ms text-base">check</span> : stepNumber}
              </div>
              <div
                className={cn(
                  "text-caption whitespace-nowrap",
                  isCurrent
                    ? "font-semibold text-primary"
                    : isReached
                      ? "text-text-primary"
                      : "text-text-muted"
                )}
              >
                {step.label}
              </div>
              {step.when ? (
                <div className="text-micro whitespace-nowrap text-text-muted">
                  {step.when}
                </div>
              ) : null}
            </div>
            {!isLast ? (
              <div
                className={cn(
                  "mx-2 mt-3.5 h-px flex-1",
                  stepNumber < activeStep ? "bg-primary" : "bg-border"
                )}
              />
            ) : null}
          </Fragment>
        )
      })}
    </div>
  )
}

function VerticalSteps({
  steps,
  activeStep,
  currentBadgeLabel,
  className,
}: {
  steps: { label: string; when?: string }[]
  activeStep: number
  currentBadgeLabel?: string
  className?: string
}) {
  return (
    <ol className={cn("flex flex-col", className)}>
      {steps.map((step, index) => {
        const stepNumber = index + 1
        const isDone = stepNumber < activeStep
        const isCurrent = stepNumber === activeStep
        const isLast = stepNumber === steps.length

        return (
          <li key={`${step.label}-${stepNumber}`} className="flex gap-3">
            <div className="flex flex-col items-center">
              <div
                aria-current={isCurrent ? "step" : undefined}
                className={cn(
                  "flex size-7 shrink-0 items-center justify-center rounded-full text-caption font-semibold tabular-nums",
                  isDone
                    ? "bg-primary text-primary-foreground"
                    : isCurrent
                      ? "border-2 border-primary bg-surface text-primary"
                      : "border border-border-strong bg-surface text-text-muted"
                )}
              >
                {isDone ? <span className="ms text-base">check</span> : stepNumber}
              </div>
              {!isLast ? (
                <div
                  className={cn(
                    "my-1 min-h-6 w-px flex-1",
                    stepNumber < activeStep ? "bg-primary" : "bg-border"
                  )}
                />
              ) : null}
            </div>
            <div className={cn("min-w-0 pt-0.5", !isLast && "pb-4")}>
              <div className="flex flex-wrap items-center gap-2">
                <span
                  className={cn(
                    "text-meta",
                    isCurrent
                      ? "font-semibold text-primary"
                      : isDone
                        ? "text-text-primary"
                        : "text-text-muted"
                  )}
                >
                  {step.label}
                </span>
                {isCurrent && currentBadgeLabel ? (
                  <span className="rounded-full bg-primary-tint px-2 py-0.5 text-micro font-semibold text-primary">
                    {currentBadgeLabel}
                  </span>
                ) : null}
              </div>
              {step.when ? (
                <div className="mt-0.5 text-caption whitespace-nowrap text-text-muted">
                  {step.when}
                </div>
              ) : null}
            </div>
          </li>
        )
      })}
    </ol>
  )
}

function Stepper({
  steps,
  current,
  currentStep,
  orientation = "auto",
  currentBadgeLabel,
  className,
}: StepperProps) {
  const activeStep = current ?? currentStep ?? 1
  const normalized = steps.map(normalizeStep)

  if (orientation === "horizontal") {
    return (
      <div data-slot="stepper" data-orientation="horizontal" className={className}>
        <HorizontalSteps steps={normalized} activeStep={activeStep} />
      </div>
    )
  }

  if (orientation === "vertical") {
    return (
      <div data-slot="stepper" data-orientation="vertical" className={className}>
        <VerticalSteps
          steps={normalized}
          activeStep={activeStep}
          currentBadgeLabel={currentBadgeLabel}
        />
      </div>
    )
  }

  return (
    <div data-slot="stepper" data-orientation="auto" className={className}>
      <VerticalSteps
        steps={normalized}
        activeStep={activeStep}
        currentBadgeLabel={currentBadgeLabel}
        className="lg:hidden"
      />
      <HorizontalSteps
        steps={normalized}
        activeStep={activeStep}
        className="hidden lg:flex"
      />
    </div>
  )
}

export { Stepper }
export type { StepperProps, StepperStep }
