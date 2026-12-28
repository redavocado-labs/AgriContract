import type { ComponentProps } from "react"

import { cn } from "@/shared/lib/utils"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"

type MoneySign = "positive" | "negative" | "neutral"
/** "inherit" takes font, size and weight from the parent (FactGrid tiles, headings). */
type MoneyEmphasis = "default" | "large" | "inherit"

interface MoneyDisplayProps extends Omit<ComponentProps<"span">, "children"> {
  /** Giá trị tuyệt đối — dấu +/- được quyết định bởi prop `sign`, không suy ra từ số âm. */
  amount: number | string
  sign?: MoneySign
  emphasis?: MoneyEmphasis
  unit?: string
}

const signStyles: Record<MoneySign, { prefix: string; className: string }> = {
  positive: { prefix: "+ ", className: "text-success" },
  negative: { prefix: "− ", className: "text-danger" },
  neutral: { prefix: "", className: "text-text-primary" },
}

const emphasisStyles: Record<MoneyEmphasis, string> = {
  default: "font-mono text-base font-medium",
  large: "font-mono text-2xl font-medium",
  inherit: "",
}

function MoneyDisplay({
  amount,
  sign = "neutral",
  emphasis = "default",
  unit = "₫",
  className,
  ...props
}: MoneyDisplayProps) {
  const { prefix, className: signClassName } = signStyles[sign]
  const formatted =
    typeof amount === "string"
      ? formatDecimalVnd(amount)
      : new Intl.NumberFormat("vi-VN", {
          minimumFractionDigits: 2,
          maximumFractionDigits: 2,
        }).format(Math.abs(amount))

  return (
    <span
      data-slot="money-display"
      className={cn(
        "whitespace-nowrap tabular-nums",
        emphasisStyles[emphasis],
        (emphasis !== "inherit" || sign !== "neutral") && signClassName,
        className
      )}
      {...props}
    >
      {prefix}
      {formatted} {unit}
    </span>
  )
}

export { MoneyDisplay }
export type { MoneySign, MoneyEmphasis }
