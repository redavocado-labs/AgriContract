import { useEffect, useState } from "react"
import { useSearchParams } from "react-router-dom"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { DataTable } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { SkeletonRow } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import { useDeadLetters } from "../hooks/use-dead-letters"
import {
  deadLetterActionSuccessNotice,
  isDeadLetterListUnsupportedError,
  type DeadLetterActionSuccessNotice,
} from "../lib/presentation"
import { parseDeadLetterSearchParams } from "../lib/query-params"
import {
  DEFAULT_DEAD_LETTER_PAGE_SIZE,
  DLQ_SERVICE_LABELS,
  MAX_DEAD_LETTER_QUEUE_LENGTH,
  type DeadLetter,
  type DeadLetterActionKind,
  type DeadLetterRoleMode,
  type DeadLetterStatusFilter,
  type DlqService,
} from "../types/dead-letter"
import {
  DeadLetterActionDialog,
  type DeadLetterActionTarget,
} from "./dead-letter-action-dialog"
import { buildDeadLetterColumns } from "./dead-letter-columns"
import { DeadLetterDetailModal } from "./dead-letter-detail-modal"
import { DeadLetterFilters } from "./dead-letter-filters"

interface DeadLetterQueueViewProps {
  roleMode: DeadLetterRoleMode
}

export function DeadLetterQueueView({ roleMode }: DeadLetterQueueViewProps) {
  const viewerUserId = useAuthStore((state) => state.userId)
  const toast = useToast()
  const [searchParams, setSearchParams] = useSearchParams()

  const { service, statusFilter, queueFilter, page } =
    parseDeadLetterSearchParams(searchParams, roleMode)

  const [detailTarget, setDetailTarget] = useState<DeadLetter | null>(null)
  const [actionTarget, setActionTarget] =
    useState<DeadLetterActionTarget | null>(null)
  const [notice, setNotice] = useState<DeadLetterActionSuccessNotice | null>(
    null
  )

  function updateParams(patch: {
    service?: DlqService
    status?: DeadLetterStatusFilter
    queue?: string
    page?: number
  }) {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        const nextService = patch.service ?? service
        const nextStatus = patch.status ?? statusFilter
        const nextQueue =
          patch.queue !== undefined ? patch.queue.trim() : queueFilter
        const nextPage = patch.page ?? 1

        next.set("service", nextService)
        next.set("status", nextStatus)
        if (nextQueue) {
          next.set("queue", nextQueue.slice(0, MAX_DEAD_LETTER_QUEUE_LENGTH))
        } else {
          next.delete("queue")
        }
        if (nextPage > 1) {
          next.set("page", String(nextPage))
        } else {
          next.delete("page")
        }
        return next
      },
      { replace: true }
    )
  }

  const query = useDeadLetters({
    service,
    status: statusFilter === "ALL" ? undefined : statusFilter,
    queue: queueFilter || undefined,
    page: page - 1,
    size: DEFAULT_DEAD_LETTER_PAGE_SIZE,
  })

  const rows = query.data?.content ?? []
  // Handling the last row of the last page leaves the URL on a page that no longer exists.
  const lastPage = Math.max(1, query.data?.totalPages ?? 1)
  const pastLastPage = query.data !== undefined && page > lastPage
  useEffect(() => {
    if (pastLastPage) updateParams({ page: lastPage })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pastLastPage, lastPage])
  const isUnsupported =
    query.isError && isDeadLetterListUnsupportedError(query.error)

  const columns = buildDeadLetterColumns({
    roleMode,
    viewerUserId,
    onSelectDetail: setDetailTarget,
    onSelectAction: (item: DeadLetter, action: DeadLetterActionKind) =>
      setActionTarget({ item, action }),
  })

  function handleCompleted(updated: DeadLetter) {
    const feedback = deadLetterActionSuccessNotice(updated.status)
    setNotice(feedback)
    toast.add({
      title: feedback.title,
      description: feedback.description,
      type: "success",
    })
  }

  return (
    <div className="space-y-6">
      {notice ? (
        <Banner role="status" variant="success">
          {notice.description
            ? `${notice.title}. ${notice.description}`
            : notice.title}
        </Banner>
      ) : null}

      <section
        aria-labelledby="dead-letter-list-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <div className="flex flex-col gap-2 border-b border-border-soft pb-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1">
            <h2
              id="dead-letter-list-heading"
              className="text-h2 font-bold text-text-primary"
            >
              {`Hàng đợi dịch vụ ${DLQ_SERVICE_LABELS[service]}`}
            </h2>
            <p className="text-caption text-text-secondary">
              Sắp xếp theo lần lỗi mới nhất trước. Mỗi dịch vụ quản lý danh sách
              thông điệp lỗi riêng.
            </p>
          </div>
          {query.data ? (
            <span className="whitespace-nowrap text-meta text-text-secondary">
              {`${query.data.totalElements} thông điệp`}
            </span>
          ) : null}
        </div>

        <DeadLetterFilters
          roleMode={roleMode}
          service={service}
          statusFilter={statusFilter}
          queueFilter={queueFilter}
          onServiceChange={(nextService) => {
            setNotice(null)
            updateParams({ service: nextService, page: 1 })
          }}
          onStatusChange={(nextStatus) =>
            updateParams({ status: nextStatus, page: 1 })
          }
          onQueueChange={(nextQueue) =>
            updateParams({ queue: nextQueue, page: 1 })
          }
        />

        {query.isPending || pastLastPage ? (
          <div className="space-y-3">
            <SkeletonRow className="h-14" />
            <SkeletonRow className="h-14" />
            <SkeletonRow className="h-14" />
          </div>
        ) : isUnsupported ? (
          <EmptyState
            icon="info"
            title="Dịch vụ này chưa hỗ trợ xem thông điệp lỗi."
            description="Hãy chọn một dịch vụ khác ở mục Dịch vụ phía trên để kiểm tra."
          />
        ) : query.isError ? (
          <ErrorState
            error={query.error}
            onRetry={() => void query.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="task_alt"
            title="Không có thông điệp lỗi"
            description={
              queueFilter || statusFilter !== "ALL"
                ? "Không có thông điệp lỗi nào khớp với bộ lọc hiện tại."
                : `Dịch vụ ${DLQ_SERVICE_LABELS[service]} hiện không có thông điệp lỗi nào.`
            }
            actionLabel={
              queueFilter || statusFilter !== "ALL"
                ? "Xem tất cả trạng thái"
                : undefined
            }
            onAction={
              queueFilter || statusFilter !== "ALL"
                ? () => updateParams({ status: "ALL", queue: "", page: 1 })
                : undefined
            }
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <DataTable
                columns={columns}
                rows={rows}
                rowKey={(row) => row.deadLetterId}
                stackBelow="xl"
                className="w-full"
              />
            </div>

            {query.data && query.data.totalPages > 1 ? (
              <Pagination
                page={page}
                totalPages={query.data.totalPages}
                onPageChange={(nextPage) => updateParams({ page: nextPage })}
              />
            ) : null}
          </>
        )}
      </section>

      <DeadLetterDetailModal
        item={detailTarget}
        service={service}
        roleMode={roleMode}
        viewerUserId={viewerUserId}
        onOpenChange={(open) => {
          if (!open) setDetailTarget(null)
        }}
        onSelectAction={(item, action) => setActionTarget({ item, action })}
      />

      <DeadLetterActionDialog
        target={actionTarget}
        service={service}
        onOpenChange={(open) => {
          if (!open) setActionTarget(null)
        }}
        onCompleted={handleCompleted}
      />
    </div>
  )
}
