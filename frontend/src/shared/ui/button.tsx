import { Button as ButtonPrimitive } from "@base-ui/react/button"
import { cva, type VariantProps } from "class-variance-authority"

import { cn } from "@/shared/lib/utils"

const buttonVariants = cva(
  "group/button inline-flex shrink-0 items-center justify-center rounded-md border border-transparent bg-clip-padding font-semibold whitespace-nowrap transition-colors outline-none select-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/40 active:not-aria-[haspopup]:translate-y-px disabled:pointer-events-none aria-invalid:border-destructive aria-invalid:ring-3 aria-invalid:ring-destructive/20 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-5",
  {
    variants: {
      variant: {
        default:
          "bg-primary text-primary-foreground hover:bg-primary-hover disabled:bg-disabled disabled:text-primary-foreground",
        outline:
          "border-border-strong bg-surface text-text-primary hover:bg-surface-muted disabled:opacity-50",
        secondary:
          "bg-secondary text-secondary-foreground hover:bg-border-soft disabled:opacity-50",
        ghost:
          "text-text-primary hover:bg-surface-muted disabled:opacity-50",
        destructive:
          "border-danger-border bg-danger-tint text-danger-strong hover:bg-danger-tint/80 focus-visible:border-danger/40 focus-visible:ring-danger/20 disabled:opacity-50",
        "destructive-solid":
          "bg-danger text-primary-foreground hover:bg-danger-strong focus-visible:border-danger/40 focus-visible:ring-danger/20 disabled:opacity-50",
        link: "min-h-11 text-primary underline-offset-4 hover:underline disabled:opacity-50",
      },
      size: {
        default: "h-11 gap-2 px-4 text-body-sm",
        lg: "h-12 gap-2 px-5 text-body-sm",
        /** Only allowed inside desktop DataTable rows (rule A-02). */
        sm: "h-9 gap-1.5 px-3 text-meta",
        icon: "size-11",
        /** @deprecated Public pages migrate to size="lg" in G4.12. */
        cta: "h-12 gap-2 px-6 text-body-sm",
      },
      fullWidth: {
        true: "w-full",
        false: "",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
      fullWidth: false,
    },
  }
)

interface ButtonProps
  extends ButtonPrimitive.Props,
    VariantProps<typeof buttonVariants> {
  fullWidth?: boolean
}

function Button({
  className,
  variant = "default",
  size = "default",
  fullWidth = false,
  ...props
}: ButtonProps) {
  return (
    <ButtonPrimitive
      data-slot="button"
      className={cn(buttonVariants({ variant, size, fullWidth, className }))}
      {...props}
    />
  )
}

export { Button, buttonVariants }
