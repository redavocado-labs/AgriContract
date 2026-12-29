import { cn } from "@/shared/lib/utils"
import { BrandLogo } from "@/shared/ui/brand-logo"
import { Skeleton, SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"

interface PageLoadingProps {
  /** Read by screen readers. */
  label: string
  /** `app` keeps the place of the side menu; `public` has only the top header. */
  shell: "app" | "public"
}

/** Whole-page skeleton shown while the session or the page code is loading. */
function PageLoading({ label, shell }: PageLoadingProps) {
  const isApp = shell === "app"

  return (
    <div
      role="status"
      className={cn(
        "min-h-screen bg-page-bg",
        isApp && "lg:grid lg:grid-cols-[264px_minmax(0,1fr)]"
      )}
    >
      <span className="sr-only">{label}</span>
      <div
        className={cn(
          "flex min-h-16 items-center justify-between border-b border-border bg-surface px-4 sm:px-6",
          isApp && "lg:hidden"
        )}
      >
        <BrandLogo />
        <Skeleton className="h-11 w-24 rounded-md" />
      </div>
      {isApp ? (
        <div className="hidden border-r border-border bg-surface lg:block">
          <div className="flex min-h-16 items-center border-b border-border-soft px-5">
            <BrandLogo showTagline />
          </div>
          <div className="space-y-7 px-5 py-7">
            {["w-3/5", "w-2/5", "w-1/2", "w-3/5", "w-2/5", "w-1/2"].map((width, index) => (
              <Skeleton key={index} className={cn("h-4", width)} />
            ))}
          </div>
        </div>
      ) : null}
      <div className={cn("px-4 pt-5 pb-12", isApp ? "lg:p-8" : "sm:px-6 lg:pt-8")}>
        <div
          className={cn(
            "mx-auto space-y-6",
            isApp ? "max-w-(--container-app)" : "max-w-(--container-public)"
          )}
        >
          <div className="space-y-3">
            <Skeleton className="h-9 w-3/5 max-w-sm" />
            <Skeleton className="h-4 w-4/5 max-w-lg" />
          </div>
          <div className="grid gap-4 sm:grid-cols-3">
            <SkeletonCard />
            <SkeletonCard className="hidden sm:flex" />
            <SkeletonCard className="hidden sm:flex" />
          </div>
          <SkeletonPanel className="h-80" />
        </div>
      </div>
    </div>
  )
}

export { PageLoading }
