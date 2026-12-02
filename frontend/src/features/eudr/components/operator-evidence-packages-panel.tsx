import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  useOperatorEvidencePackages,
  useRegenerateEvidencePackage,
} from "../hooks/use-eudr"
import { getEvidencePackageActions } from "../lib/available-actions"
import { evidencePackageStatusMeta } from "../lib/presentation"

export function OperatorEvidencePackagesPanel() {
  const { roles } = useAuthStore()
  const toast = useToast()
  const query = useOperatorEvidencePackages()
  const regenerateMutation = useRegenerateEvidencePackage()

  async function handleRegenerate(packageId: string) {
    try {
      await regenerateMutation.mutateAsync(packageId)
      toast.add({
        title: "Đã xếp hàng tạo lại tệp gói bằng chứng (giữ nguyên mã băm đóng băng).",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <section className="overflow-hidden rounded-lg border border-border bg-surface">
      <div className="border-b border-border-soft px-5 py-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Gói bằng chứng EUDR của hợp đồng
        </h2>
        <p className="text-caption text-text-secondary">
          Theo dõi các gói bằng chứng bị lỗi tạo tệp để chạy lại mà không làm thay đổi nội dung và mã băm đã đóng băng.
        </p>
      </div>

      {query.isPending ? (
        <div className="p-5">
          <Skeleton className="h-24 w-full" />
        </div>
      ) : query.isError ? (
        <div className="p-5">
          <ErrorState
            error={query.error}
            title="Chưa tải được danh sách gói bằng chứng"
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : (query.data ?? []).length === 0 ? (
        <div className="p-5">
          <EmptyState
            icon="task_alt"
            title="Không có gói bằng chứng nào cần xử lý"
            description="Tất cả gói bằng chứng EUDR hiện đang ở trạng thái bình thường."
          />
        </div>
      ) : (
        <div className="divide-y divide-border-soft">
          {(query.data ?? []).map((pkg) => {
            const meta = evidencePackageStatusMeta(pkg.status)
            const actions = getEvidencePackageActions(pkg, roles)
            return (
              <div
                key={pkg.packageId}
                className="grid gap-3 px-5 py-4 md:grid-cols-[minmax(0,1fr)_auto] md:items-center"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-mono text-meta font-semibold text-text-primary">
                      {`HĐ ${pkg.contractId.slice(0, 8)}`}
                    </span>
                    <StatusBadge variant={meta.variant}>
                      {meta.label}
                    </StatusBadge>
                  </div>
                  <p className="truncate text-caption text-text-secondary">
                    {`Đóng băng lúc ${vietnamTime(pkg.frozenAt).replace(" (giờ Việt Nam)", "")} · Hash ${pkg.packageHash.slice(0, 16)}…`}
                  </p>
                </div>
                {actions.canRegenerate ? (
                  <Button
                    type="button"
                    variant="outline"
                    disabled={regenerateMutation.isPending}
                    onClick={() => void handleRegenerate(pkg.packageId)}
                  >
                    <span className="ms text-base">refresh</span>
                    <span>Tạo lại tệp</span>
                  </Button>
                ) : null}
              </div>
            )
          })}
        </div>
      )}
    </section>
  )
}
