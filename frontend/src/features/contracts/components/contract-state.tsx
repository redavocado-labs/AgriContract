import { ErrorState } from "@/shared/ui/error-state"
import { SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { statusLabels } from "../types/presentation"

export function ContractLoading() {
  return (
    <div role="status" aria-label="Đang tải hợp đồng" className="space-y-3">
      <SkeletonCard className="h-24" />
      <SkeletonPanel className="h-48" />
    </div>
  )
}
export function ContractFailure({
  error,
  retry,
}: {
  error: unknown
  retry: () => void
}) {
  return (
    <ErrorState
      error={error}
      entityName="hợp đồng"
      backHref="/contracts"
      backLabel="Về danh sách hợp đồng"
      forbiddenDescription="Hợp đồng chỉ hiển thị cho hai bên tham gia."
      onRetry={retry}
    />
  )
}
export function ContractBadge({ status }: { status: string }) {
  return (
    <StatusBadge
      className="whitespace-normal leading-5"
      variant={
        status === "ACTIVE"
          ? "success"
          : status === "SIGNED" ||
              status === "REPLACEMENT_PENDING" ||
              status === "SUPERSEDE_REFUND_PENDING"
            ? "warning"
            : status === "ACTIVATION_FAILED"
              ? "danger"
              : "neutral"
      }
    >
      {statusLabels[status] ?? "Trạng thái chưa nhận biết"}
    </StatusBadge>
  )
}
