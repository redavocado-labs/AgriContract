import { parseApiError } from "@/shared/api/errors"
import { EmptyState } from "@/shared/ui/empty-state"

interface ErrorStateProps {
  error: unknown
  onRetry?: () => void
  title?: string
  description?: string
  forbiddenTitle?: string
  forbiddenDescription?: string
  retryLabel?: string
  className?: string
}

function ErrorState({
  error,
  onRetry,
  title = "Không tải được dữ liệu",
  description,
  forbiddenTitle = "Bạn không có quyền truy cập nội dung này",
  forbiddenDescription = "Vui lòng kiểm tra lại tài khoản hoặc liên hệ quản trị viên.",
  retryLabel = "Thử lại",
  className,
}: ErrorStateProps) {
  const parsed = parseApiError(error)

  if (parsed.status === 403) {
    return (
      <EmptyState
        icon="lock"
        title={forbiddenTitle}
        description={forbiddenDescription}
        className={className}
      />
    )
  }

  return (
    <EmptyState
      variant="error"
      title={title}
      description={description ?? parsed.message}
      actionLabel={onRetry ? retryLabel : undefined}
      onAction={onRetry}
      className={className}
    />
  )
}

export { ErrorState }
export type { ErrorStateProps }
