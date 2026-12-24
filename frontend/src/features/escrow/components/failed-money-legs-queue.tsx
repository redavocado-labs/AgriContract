import { useState } from "react"
import { Link } from "react-router-dom"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { DataTable } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import type { FailedMoneyLeg, FailedMoneyLegKind } from "../api/failed-legs"
import { useFailedMoneyLegs } from "../hooks/use-failed-legs"
import {
  failedLegKindMeta,
  failedLegRetryErrorMessage,
} from "../lib/failed-legs-presentation"
import { shortContractCode } from "../lib/presentation"
import {
  buildFailedMoneyLegColumns,
  type RetryableLeg,
} from "./failed-money-leg-columns"
import { FailedMoneyLegConfirmDialog } from "./failed-money-leg-confirm-dialog"

type KindFilter = "ALL" | FailedMoneyLegKind

const KIND_OPTIONS = [
  { key: "ALL", label: "Tất cả" },
  { key: "DEPOSIT_LOCK", label: "Khoá cọc" },
  { key: "REMEDY_LEG", label: "Lệnh chế tài" },
  { key: "SETTLEMENT_LEG", label: "Lệnh thanh toán" },
]

interface FailedMoneyLegsQueueProps {
  highlightContractId?: string | null
}

function legRowKey(row: FailedMoneyLeg, index: number): string {
  return `${row.kind}-${row.contractId}-${row.milestoneId ?? "contract"}-${index}`
}

export function FailedMoneyLegsQueue({
  highlightContractId,
}: FailedMoneyLegsQueueProps) {
  const viewerRoles = useAuthStore((state) => state.roles)
  const toast = useToast()

  const [kind, setKind] = useState<KindFilter>("ALL")
  const [page, setPage] = useState(0)
  const [confirmTarget, setConfirmTarget] = useState<RetryableLeg | null>(null)
  const [acceptedNotice, setAcceptedNotice] = useState<string | null>(null)

  const normalizedHighlight = highlightContractId?.trim().toLowerCase() || null

  const query = useFailedMoneyLegs({
    kind: kind === "ALL" ? undefined : kind,
    page,
    size: 20,
  })

  const rows = query.data?.content ?? []
  const highlightedMatches = normalizedHighlight
    ? rows.filter((row) => row.contractId.toLowerCase() === normalizedHighlight)
        .length
    : 0

  const columns = buildFailedMoneyLegColumns({
    normalizedHighlight,
    viewerRoles,
    onSelectRetry: setConfirmTarget,
  })

  function handleAccepted(leg: FailedMoneyLeg) {
    const message = "Đã gửi yêu cầu. Kết quả cập nhật sau ít phút."
    setAcceptedNotice(`${shortContractCode(leg.contractId)}: ${message}`)
    toast.add({ title: message, type: "success" })
  }

  return (
    <div className="space-y-6">
      {acceptedNotice ? (
        <Banner role="status" variant="success">
          {acceptedNotice}
        </Banner>
      ) : null}

      {normalizedHighlight ? (
        <Banner variant="info">
          {highlightedMatches > 0
            ? `Đang làm nổi bật ${highlightedMatches} lệnh lỗi của hợp đồng ${shortContractCode(normalizedHighlight)} trên trang này.`
            : `Đang mở theo liên kết hợp đồng ${shortContractCode(normalizedHighlight)}. Chưa có lệnh lỗi khớp trên trang này.`}
        </Banner>
      ) : null}

      <section
        aria-labelledby="failed-legs-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <div className="flex flex-col gap-3 border-b border-border-soft pb-4 sm:flex-row sm:flex-wrap sm:items-center sm:justify-between">
          <div className="space-y-1">
            <h2
              id="failed-legs-heading"
              className="text-h2 font-bold text-text-primary"
            >
              Hàng đợi lệnh tiền lỗi
            </h2>
            <p className="text-caption text-text-secondary">
              Sắp xếp theo lỗi cũ nhất trước. Cần xử lý đợt khoá tiền giao hàng
              lỗi?{" "}
              <Link
                to="/operations/milestone-funding"
                className="font-medium text-primary hover:underline"
              >
                Mở hàng đợi đợt khoá tiền lỗi
              </Link>
              .
            </p>
          </div>
          {query.data ? (
            <span className="whitespace-nowrap text-meta text-text-secondary">
              {`${query.data.totalElements} lệnh lỗi`}
            </span>
          ) : null}
        </div>

        <SegmentedControl
          options={KIND_OPTIONS}
          value={kind}
          onChange={(value) => {
            setKind(value as KindFilter)
            setPage(0)
          }}
          aria-label="Lọc loại lệnh tiền lỗi"
        />

        {query.isPending ? (
          <div className="space-y-3">
            <Skeleton className="h-14 w-full" />
            <Skeleton className="h-14 w-full" />
            <Skeleton className="h-14 w-full" />
          </div>
        ) : query.isError ? (
          <ErrorState
            error={query.error}
            title={failedLegRetryErrorMessage(query.error)}
            onRetry={() => void query.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="task_alt"
            title="Không có lệnh tiền lỗi"
            description={
              kind === "ALL"
                ? "Tất cả lệnh khoá cọc, chế tài và thanh toán hiện đều bình thường."
                : `Hiện không có lệnh ${failedLegKindMeta(kind).label.toLowerCase()} nào bị lỗi.`
            }
            actionLabel={kind !== "ALL" ? "Xem tất cả" : undefined}
            onAction={
              kind !== "ALL"
                ? () => {
                    setKind("ALL")
                    setPage(0)
                  }
                : undefined
            }
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <DataTable
                columns={columns}
                rows={rows}
                rowKey={(row) => legRowKey(row, rows.indexOf(row))}
                rowClassName={(row) =>
                  normalizedHighlight !== null &&
                  row.contractId.toLowerCase() === normalizedHighlight
                    ? "bg-info-tint/60"
                    : undefined
                }
                className="w-max min-w-full lg:w-full"
              />
            </div>

            {query.data && query.data.totalPages > 1 ? (
              <Pagination
                page={page + 1}
                totalPages={query.data.totalPages}
                onPageChange={(nextPage) => setPage(nextPage - 1)}
              />
            ) : null}
          </>
        )}
      </section>

      <FailedMoneyLegConfirmDialog
        leg={confirmTarget}
        onOpenChange={(open) => {
          if (!open) setConfirmTarget(null)
        }}
        onAccepted={handleAccepted}
      />
    </div>
  )
}
