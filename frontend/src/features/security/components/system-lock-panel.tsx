import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DataTable } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { SkeletonPanel, SkeletonRow } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { systemLockError } from "../api/system-lock"
import { useSystemLockStatus } from "../hooks/use-system-lock"
import { systemLockHistoryColumns } from "./system-lock-history-columns"

export function SystemLockPanel() {
  const query = useSystemLockStatus()

  return (
    <div className="space-y-5">
      <Banner variant="info">
        Chỉ đơn vị xác minh độc lập được khoá hoặc mở khoá. Quản trị viên chỉ
        xem.
      </Banner>

      {query.isPending ? (
        <div
          role="status"
          aria-label="Đang tải trạng thái khoá khẩn cấp"
          className="space-y-3"
        >
          <SkeletonRow className="h-16" />
          <SkeletonPanel className="h-48" />
        </div>
      ) : query.isError ? (
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <span>{systemLockError(query.error)}</span>
            <Button
              type="button"
              variant="outline"
              onClick={() => void query.refetch()}
            >
              <span>Thử lại</span>
            </Button>
          </div>
        </Banner>
      ) : (
        <>
          <Banner
            role="status"
            variant={query.data.locked ? "danger" : "success"}
          >
            {query.data.locked
              ? query.data.since
                ? `Hệ thống đang bị khoá khẩn cấp từ ${vietnamTime(query.data.since)}`
                : "Hệ thống đang bị khoá khẩn cấp."
              : "Hệ thống đang hoạt động bình thường"}
          </Banner>

          <section className="space-y-3">
            <h2 className="text-h3 font-bold text-text-primary">
              Lịch sử khoá khẩn cấp
            </h2>

            {query.data.history.length === 0 ? (
              <EmptyState
                title="Chưa từng có lần khoá nào."
                description="Mọi thao tác khoá hoặc mở khoá từ đơn vị xác minh độc lập sẽ được ghi nhận tại đây."
              />
            ) : (
              <>
                <ul className="space-y-3 md:hidden">
                  {query.data.history.map((entry, index) => (
                    <li
                      key={`${entry.occurredAt}-${entry.action}-${index}`}
                      className="space-y-2 rounded-md border border-border bg-surface p-4"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <StatusBadge
                          variant={
                            entry.action === "LOCKED" ? "danger" : "success"
                          }
                        >
                          {entry.action === "LOCKED" ? "Khoá" : "Mở khoá"}
                        </StatusBadge>
                        <span className="text-caption text-text-secondary">
                          {vietnamTime(entry.occurredAt)}
                        </span>
                      </div>
                      <p className="break-words text-body-sm text-text-primary">
                        {entry.reason}
                      </p>
                      <p className="font-mono text-caption text-text-secondary">
                        {`Đơn vị xác minh: ${entry.verifierOrgId}`}
                      </p>
                    </li>
                  ))}
                </ul>

                <div className="hidden overflow-x-auto md:block">
                  <DataTable
                    columns={systemLockHistoryColumns}
                    rows={query.data.history}
                    rowKey={(entry) =>
                      `${entry.occurredAt}-${entry.action}-${entry.verifierOrgId}-${entry.reason}`
                    }
                    className="w-max min-w-full lg:w-full"
                  />
                </div>
              </>
            )}
          </section>
        </>
      )}
    </div>
  )
}
