import type { ReactNode } from "react"

import { cn } from "@/shared/lib/utils"
import { Footer } from "@/shared/ui/footer"

interface PublicShellProps {
  header: ReactNode
  footer?: ReactNode
  children: ReactNode
  className?: string
}

function PublicShell({
  header,
  footer = <Footer />,
  children,
  className,
}: PublicShellProps) {
  return (
    <div
      data-slot="public-shell"
      className={cn("flex min-h-screen flex-col bg-page-bg", className)}
    >
      {header}
      <main className="animate-page-in mx-auto w-full max-w-(--container-public) flex-1 space-y-6 px-4 pt-5 pb-12 sm:px-6 lg:pt-8 lg:pb-16">
        {children}
      </main>
      {footer}
    </div>
  )
}

export { PublicShell }
export type { PublicShellProps }
