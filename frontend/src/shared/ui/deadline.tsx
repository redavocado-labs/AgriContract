import { useEffect, useRef, useState, type ComponentProps } from "react"

import { cn } from "@/shared/lib/utils"

interface DeadlineProps extends Omit<ComponentProps<"span">, "children"> {
  /** Target deadline timestamp (UTC ISO string or Date). */
  dueAt?: string | Date
  /** Countdown duration in seconds (e.g. OTP timer). Changing resets the timer. */
  seconds?: number
  /** `pill` renders a semantic badge; `inline` renders compact text. */
  format?: "pill" | "inline"
  /** Optional prefix label (e.g. "Hạn giao"). */
  label?: string
  onExpire?: () => void
}

function formatClock(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds))
  const minutes = Math.floor(safe / 60)
  const secs = safe % 60
  return `${String(minutes).padStart(2, "0")}:${String(secs).padStart(2, "0")}`
}

function formatRelativeSeconds(diffSeconds: number): {
  text: string
  tone: "ok" | "warn" | "fail"
} {
  if (diffSeconds <= 0) {
    const overdueDays = Math.floor(Math.abs(diffSeconds) / 86_400)
    return {
      text: overdueDays > 0 ? `quá hạn ${overdueDays} ngày` : "đã hết hạn",
      tone: "fail",
    }
  }
  if (diffSeconds < 3_600) {
    return { text: `còn ${formatClock(diffSeconds)}`, tone: "warn" }
  }
  if (diffSeconds < 86_400) {
    const hours = Math.ceil(diffSeconds / 3_600)
    return { text: `còn ${hours} giờ`, tone: "warn" }
  }
  const days = Math.ceil(diffSeconds / 86_400)
  return {
    text: `còn ${days} ngày`,
    tone: days <= 2 ? "warn" : "ok",
  }
}

const pillToneClass = {
  ok: "bg-success-tint text-success-strong",
  warn: "bg-warning-tint text-warning-strong",
  fail: "bg-danger-tint text-danger-strong",
}

const inlineToneClass = {
  ok: "text-text-secondary",
  warn: "text-warning font-semibold",
  fail: "text-danger font-semibold",
}

function initialRemaining(dueAt?: string | Date, seconds?: number): number {
  if (typeof seconds === "number") return Math.max(0, Math.floor(seconds))
  if (dueAt !== undefined) {
    const targetMs = typeof dueAt === "string" ? Date.parse(dueAt) : dueAt.getTime()
    if (!Number.isNaN(targetMs)) {
      return Math.floor((targetMs - Date.now()) / 1000)
    }
  }
  return 0
}

function Deadline({
  dueAt,
  seconds,
  format = "pill",
  label,
  onExpire,
  className,
  ...props
}: DeadlineProps) {
  const isClockMode = typeof seconds === "number"
  const [remaining, setRemaining] = useState(() =>
    initialRemaining(dueAt, seconds)
  )
  const expiredRef = useRef(false)

  useEffect(() => {
    setRemaining(initialRemaining(dueAt, seconds))
    expiredRef.current = false
  }, [dueAt, seconds])

  useEffect(() => {
    const timer = setInterval(() => {
      if (isClockMode) {
        setRemaining((prev) => (prev > 0 ? prev - 1 : 0))
      } else if (dueAt !== undefined) {
        setRemaining(initialRemaining(dueAt))
      }
    }, 1000)
    return () => clearInterval(timer)
  }, [dueAt, isClockMode])

  useEffect(() => {
    if (remaining <= 0 && !expiredRef.current) {
      expiredRef.current = true
      onExpire?.()
    }
  }, [remaining, onExpire])

  if (isClockMode) {
    const clockText = formatClock(remaining)
    const displayText = label ? `${label}: ${clockText}` : clockText
    return (
      <span
        data-slot="deadline"
        className={cn(
          "font-mono whitespace-nowrap tabular-nums",
          format === "pill"
            ? cn(
                "inline-flex items-center rounded-full px-2.5 py-1 text-caption font-semibold leading-none",
                remaining <= 0 ? pillToneClass.fail : pillToneClass.warn
              )
            : "text-body font-semibold text-text-primary",
          className
        )}
        {...props}
      >
        {displayText}
      </span>
    )
  }

  const relative = formatRelativeSeconds(remaining)
  const displayText = label ? `${label} · ${relative.text}` : relative.text

  return (
    <span
      data-slot="deadline"
      className={cn(
        "whitespace-nowrap tabular-nums",
        format === "pill"
          ? cn(
              "inline-flex items-center rounded-full px-2.5 py-1 text-caption font-semibold leading-none",
              pillToneClass[relative.tone]
            )
          : cn("text-caption", inlineToneClass[relative.tone]),
        className
      )}
      {...props}
    >
      {displayText}
    </span>
  )
}

export { Deadline }
export type { DeadlineProps }
