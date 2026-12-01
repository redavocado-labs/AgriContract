import { cn } from "@/shared/lib/utils"

interface BrandLogoProps {
  /** Use on dark backgrounds like the internal console sidebar. */
  inverted?: boolean
  size?: "sm" | "md"
  className?: string
}

function BrandLogo({
  inverted = false,
  size = "md",
  className,
}: BrandLogoProps) {
  return (
    <span
      data-slot="brand-logo"
      className={cn("inline-flex items-center gap-2 whitespace-nowrap", className)}
    >
      <img
        src="/logo-mark.png"
        alt=""
        aria-hidden="true"
        className={cn(
          "shrink-0 object-contain",
          size === "sm" ? "h-6 w-auto" : "h-7 w-auto",
          inverted && "rounded-sm bg-surface p-0.5"
        )}
      />
      <span
        className={cn(
          "font-bold tracking-tight",
          size === "sm" ? "text-h3" : "text-h2",
          inverted ? "text-primary-foreground" : "text-primary"
        )}
      >
        AgriContract
      </span>
    </span>
  )
}

export { BrandLogo }
export type { BrandLogoProps }
