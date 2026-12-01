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
      className={cn("inline-flex items-center", className)}
    >
      <img
        src="/logo-mark.png"
        alt="AgriContract"
        className={cn(
          "shrink-0 object-contain",
          size === "sm" ? "h-8 w-auto" : "h-9 w-auto",
          inverted && "rounded-sm bg-surface p-0.5"
        )}
      />
    </span>
  )
}

export { BrandLogo }
export type { BrandLogoProps }
