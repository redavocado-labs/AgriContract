import { useState } from "react"
import { useNavigate } from "react-router-dom"

import {
  COFFEE_TYPE_LABEL,
  formatKg,
  rfqStatusMeta,
  useMyRfqs,
  type RfqStatus,
} from "@/features/rfq"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"

type StatusFilter = "ALL" | RfqStatus

const STATUS_FILTERS: { key: StatusFilter; label: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "OPEN", label: "Đang mở" },
  { key: "DRAFT", label: "Bản nháp" },
  { key: "CLOSED", label: "Đã đóng" },
]

export function RfqsPage() {
  const navigate = useNavigate()
  const [filter, setFilter] = useState<StatusFilter>("ALL")
  const [page, setPage] = useState(0)

  const statusParam = filter === "ALL" ? undefined : filter
  const query = useMyRfqs(statusParam, page)
  const items = query.data?.content ?? []
  const totalPages = query.data?.totalPages ?? 1

  return (
    <AppPageShell crumbs={[]}>
      <title>Yêu cầu báo giá — AgriContract</title>

      <PageHeader
        title="Yêu cầu báo giá (RFQ)"
        subtitle="Đăng nhu cầu mua cà phê để hệ thống chấm điểm nguồn hàng phù hợp (ngưỡng 75/100)."
        action={
          <Button
            size="lg"
            className="w-full sm:w-auto"
            onClick={() => navigate("/workspace/rfq/new")}
          >
            <span>Tạo yêu cầu báo giá</span>
          </Button>
        }
      />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <SegmentedControl
          options={STATUS_FILTERS}
          value={filter}
          onChange={(next) => {
            setFilter(next as StatusFilter)
            setPage(0)
          }}
          aria-label="Lọc yêu cầu báo giá theo trạng thái"
        />
      </div>

      {query.isPending ? (
        <div className="space-y-3" role="status" aria-label="Đang tải danh sách yêu cầu">
          <Skeleton className="h-24 w-full rounded-lg" />
          <Skeleton className="h-24 w-full rounded-lg" />
          <Skeleton className="h-24 w-full rounded-lg" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách yêu cầu báo giá"
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="request_quote"
          title="Chưa có yêu cầu báo giá nào"
          description="Tạo yêu cầu báo giá để hệ thống tự tìm các nguồn cà phê phù hợp với chất lượng và giá trần của bạn."
          actionLabel="Tạo yêu cầu báo giá"
          onAction={() => navigate("/workspace/rfq/new")}
        />
      ) : (
        <section className="overflow-hidden rounded-lg border border-border bg-surface">
          <div className="divide-y divide-border-soft">
            {items.map((rfq) => {
              const status = rfqStatusMeta(rfq.status)
              const ceiling = formatDecimalVnd(String(rfq.priceCeiling))
              const title = `${COFFEE_TYPE_LABEL[rfq.coffeeType]} · ${formatKg(rfq.quantityKg)}`
              const meta = `Trần ${ceiling} ₫/kg · Cần trước ${vietnamTime(rfq.needByDate)} · Phiên bản ${rfq.version}${rfq.requireEudrPass ? " · Bắt buộc EUDR" : ""}`

              return (
                <ActionRow
                  key={rfq.rfqId}
                  lead={
                    <span className="flex size-10 items-center justify-center rounded-md bg-primary-tint text-primary">
                      <span className="ms text-xl">request_quote</span>
                    </span>
                  }
                  title={title}
                  meta={meta}
                  badge={status.label}
                  tone={status.variant}
                  cta={rfq.status === "OPEN" ? "Xem nguồn khớp" : "Xem chi tiết"}
                  ctaVariant={rfq.status === "OPEN" ? "default" : "outline"}
                  to={`/workspace/rfq/${encodeURIComponent(rfq.rfqId)}`}
                />
              )
            })}
          </div>
        </section>
      )}

      {totalPages > 1 ? (
        <Pagination page={page} totalPages={totalPages} onPageChange={setPage} />
      ) : null}
    </AppPageShell>
  )
}
