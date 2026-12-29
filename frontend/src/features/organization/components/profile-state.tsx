import { Skeleton, SkeletonRow } from "@/shared/ui/skeleton"
import { ErrorState } from "@/shared/ui/error-state"

export function ProfileLoading() {
  return (
    <div
      role="status"
      aria-label="Đang tải hồ sơ doanh nghiệp"
      className="space-y-4 rounded-md border border-border bg-surface p-6"
    >
      <p className="text-sm text-text-secondary">
        Đang tải hồ sơ doanh nghiệp…
      </p>
      <Skeleton className="h-6 w-2/3" />
      <div className="grid gap-4 sm:grid-cols-2">
        {[0, 1, 2, 3].map((key) => (
          <SkeletonRow key={key} className="h-16" />
        ))}
      </div>
    </div>
  )
}

export function ProfileError({
  error,
  retry,
}: {
  error: unknown
  retry: () => void
}) {
  return (
    <ErrorState
      error={error}
      title="Chưa tải được dữ liệu tài khoản"
      onRetry={retry}
    />
  )
}
