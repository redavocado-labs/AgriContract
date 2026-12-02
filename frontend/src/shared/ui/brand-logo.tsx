import { cn } from "@/shared/lib/utils"

export const BRAND_TAGLINE = "Rooted in trust. Built for trade."

interface BrandLogoProps {
  /** Use on dark backgrounds like the internal console sidebar or footer. */
  inverted?: boolean
  size?: "sm" | "md"
  /** Show the brand tagline under the wordmark. */
  showTagline?: boolean
  className?: string
}

function BrandLogo({
  inverted = false,
  size = "md",
  showTagline = false,
  className,
}: BrandLogoProps) {
  return (
    <span
      data-slot="brand-logo"
      className={cn("inline-flex items-center gap-2.5", className)}
    >
      <img
        src="/logo-mark.svg"
        alt=""
        aria-hidden="true"
        className={cn(
          "block shrink-0 object-contain",
          size === "sm" ? "size-8" : "size-9"
        )}
      />
      <span className="flex flex-col leading-none">
        <span
          className={cn(
            "font-bold tracking-tight whitespace-nowrap",
            size === "sm" ? "text-base" : "text-h3",
            "leading-none",
            inverted ? "text-primary-foreground" : "text-primary"
          )}
        >
          AgriContract
        </span>
        {showTagline ? (
          <span
            aria-hidden="true"
            className={cn(
              "mt-1 text-micro font-medium tracking-normal whitespace-nowrap",
              inverted ? "text-primary-foreground/75" : "text-text-secondary"
            )}
          >
            {BRAND_TAGLINE}
          </span>
        ) : null}
      </span>
    </span>
  )
}

export { BrandLogo }
export type { BrandLogoProps }
