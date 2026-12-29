import type { ComponentProps } from "react"

import { cn } from "@/shared/lib/utils"

function Skeleton({ className, ...props }: ComponentProps<"div">) {
  return (
    <div
      data-slot="skeleton"
      className={cn("skeleton-shimmer rounded", className)}
      {...props}
    />
  )
}

interface SkeletonShapeProps {
  /** Give the height of the real content so nothing jumps when data arrives. */
  className?: string
}

/** A row inside a card: icon, two lines of text, a status on the right. */
function SkeletonRow({ className }: SkeletonShapeProps) {
  return (
    <div className={cn("flex h-14 items-center gap-3", className)}>
      <Skeleton className="size-9 shrink-0 rounded-full" />
      <div className="min-w-0 flex-1 space-y-2">
        <Skeleton className="h-3 w-1/2" />
        <Skeleton className="h-3 w-1/3" />
      </div>
      <Skeleton className="h-5 w-16 shrink-0 rounded-full" />
    </div>
  )
}

/** A few lines of running text inside a card. */
function SkeletonText({ className }: SkeletonShapeProps) {
  return (
    <div className={cn("flex h-24 flex-col justify-center gap-3", className)}>
      <Skeleton className="h-3 w-full" />
      <Skeleton className="h-3 w-11/12" />
      <Skeleton className="h-3 w-3/5" />
    </div>
  )
}

/** A record card in a list: title and status, then a line of details. */
function SkeletonCard({ className }: SkeletonShapeProps) {
  return (
    <div
      className={cn(
        "flex h-24 flex-col justify-center gap-3 overflow-hidden rounded-lg border border-border bg-surface px-5",
        className
      )}
    >
      <div className="flex items-center justify-between gap-4">
        <Skeleton className="h-4 w-2/5" />
        <Skeleton className="h-5 w-16 shrink-0 rounded-full" />
      </div>
      <Skeleton className="h-3 w-3/5" />
    </div>
  )
}

/** A large card: heading, then as many rows as the height allows. */
function SkeletonPanel({ className }: SkeletonShapeProps) {
  return (
    <div
      className={cn(
        "h-64 overflow-hidden rounded-lg border border-border bg-surface px-5 pt-5",
        className
      )}
    >
      <Skeleton className="mb-3 h-5 w-1/3" />
      {[0, 1, 2, 3, 4].map((row) => (
        <SkeletonRow key={row} />
      ))}
    </div>
  )
}

export { Skeleton, SkeletonCard, SkeletonPanel, SkeletonRow, SkeletonText }
