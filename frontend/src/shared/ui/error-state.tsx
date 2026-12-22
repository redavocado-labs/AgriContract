import { parseApiError } from "@/shared/api/errors"
import { login } from "@/shared/auth/keycloak"
import { EmptyState } from "@/shared/ui/empty-state"

type ErrorStateKind =
  | "session"
  | "not_found"
  | "forbidden"
  | "network"
  | "server"
  | "client"

interface ErrorStateProps {
  error?: unknown
  /** Explicit classification override when the page already knows the error kind (e.g. client-side missing item or invalid ID). */
  kind?: ErrorStateKind
  /** Entity name used to build Vietnamese 404/403 copy (e.g. "hợp đồng", "lô đất"). */
  entityName?: string
  /** Destination for the back link on 404/403 states. */
  backHref?: string
  backLabel?: string
  onRetry?: () => void
  title?: string
  description?: string
  notFoundTitle?: string
  notFoundDescription?: string
  forbiddenTitle?: string
  forbiddenDescription?: string
  retryLabel?: string
  className?: string
}

function classifyError(
  error: unknown,
  explicitKind?: ErrorStateKind,
  hasResourceContext?: boolean
): ErrorStateKind {
  if (explicitKind) return explicitKind
  const parsed = parseApiError(error)
  if (parsed.status === 401) return "session"
  if (parsed.status === 404) return "not_found"
  if (
    parsed.status === 400 &&
    (hasResourceContext || /NOT_FOUND|INVALID_ID|INVALID_UUID/i.test(parsed.code))
  ) {
    return "not_found"
  }
  if (parsed.status === 403) return "forbidden"
  if (parsed.status === 0 || parsed.code === "NETWORK_ERROR") return "network"
  if (parsed.status >= 500) return "server"
  return "client"
}

function ErrorState({
  error,
  kind,
  entityName,
  backHref,
  backLabel,
  onRetry,
  title,
  description,
  notFoundTitle,
  notFoundDescription,
  forbiddenTitle,
  forbiddenDescription,
  retryLabel = "Thử lại",
  className,
}: ErrorStateProps) {
  const parsed = parseApiError(error)
  const resolvedKind = classifyError(
    error,
    kind,
    Boolean(entityName || backHref)
  )

  if (resolvedKind === "session") {
    return (
      <EmptyState
        role="alert"
        variant="error"
        icon="lock"
        title={title ?? "Phiên đăng nhập đã hết hạn"}
        description={
          description ?? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
        }
        actionLabel="Đăng nhập lại"
        onAction={() => void login()}
        className={className}
      />
    )
  }

  if (resolvedKind === "not_found") {
    return (
      <EmptyState
        icon="search_off"
        title={
          notFoundTitle ??
          (entityName ? `Không tìm thấy ${entityName}` : "Không tìm thấy nội dung")
        }
        description={
          notFoundDescription ??
          "Kiểm tra lại đường dẫn hoặc quay về danh sách."
        }
        actionLabel={backHref ? (backLabel ?? "Quay lại") : undefined}
        actionHref={backHref}
        className={className}
      />
    )
  }

  if (resolvedKind === "forbidden") {
    return (
      <EmptyState
        icon="lock"
        title={
          forbiddenTitle ??
          (entityName
            ? `Bạn không xem được ${entityName} này`
            : "Bạn không xem được nội dung này")
        }
        description={
          forbiddenDescription ??
          "Tài khoản hiện tại không thuộc phạm vi được xem nội dung này."
        }
        actionLabel={backHref ? (backLabel ?? "Quay lại") : undefined}
        actionHref={backHref}
        className={className}
      />
    )
  }

  if (resolvedKind === "network") {
    return (
      <EmptyState
        role="alert"
        variant="error"
        title={title ?? "Không kết nối được máy chủ"}
        description={
          description ??
          (title
            ? "Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại."
            : "Kiểm tra mạng rồi thử lại.")
        }
        actionLabel={onRetry ? retryLabel : undefined}
        onAction={onRetry}
        className={className}
      />
    )
  }

  if (resolvedKind === "server") {
    return (
      <EmptyState
        role="alert"
        variant="error"
        title={title ?? "Hệ thống đang bận"}
        description={description ?? "Vui lòng thử lại sau ít phút."}
        actionLabel={onRetry ? retryLabel : undefined}
        onAction={onRetry}
        className={className}
      />
    )
  }

  return (
    <EmptyState
      role="alert"
      variant="error"
      title={title ?? "Không tải được dữ liệu"}
      description={description ?? parsed.message}
      actionLabel={onRetry ? retryLabel : undefined}
      onAction={onRetry}
      className={className}
    />
  )
}

export { ErrorState }
export type { ErrorStateKind, ErrorStateProps }
