import { useState } from "react"
import { Link } from "react-router-dom"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Pagination } from "@/shared/ui/pagination"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import type { EscrowDirection } from "../api/escrow"
import { useMyEscrowEntries } from "../hooks/use-escrow"
import {
  escrowDirectionMeta,
  escrowEntryTypeLabel,
  escrowErrorMessage,
  escrowFundTypeLabel,
  ictStartOfDay,
  ictStartOfNextDay,
  shortContractCode,
  validateIctDateRange,
} from "../lib/presentation"

type DirectionFilter = "ALL" | EscrowDirection

const DIRECTION_OPTIONS = [
  { key: "ALL", label: "Tất cả" },
  { key: "LOCKED", label: "Khoá vào ký quỹ" },
  { key: "IN", label: "Nhận về" },
  { key: "OUT", label: "Trả cho bên kia" },
]

export function EscrowEntriesCard() {
  const [direction, setDirection] = useState<DirectionFilter>("ALL")
  const [fromDate, setFromDate] = useState("")
  const [toDate, setToDate] = useState("")
  const [page, setPage] = useState(0)

  const rangeError =
    fromDate && toDate ? validateIctDateRange(fromDate, toDate) : null

  const query = useMyEscrowEntries(
    {
      direction: direction === "ALL" ? undefined : direction,
      from: fromDate ? ictStartOfDay(fromDate) : undefined,
      to: toDate ? ictStartOfNextDay(toDate) : undefined,
      page,
      size: 20,
    },
    rangeError === null
  )

  const hasFilters = direction !== "ALL" || Boolean(fromDate) || Boolean(toDate)
  const items = query.data?.content ?? []

  function clearFilters() {
    setDirection("ALL")
    setFromDate("")
    setToDate("")
    setPage(0)
  }

  return (
    <section
      aria-labelledby="escrow-entries-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2
          id="escrow-entries-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Lịch sử giao dịch ký quỹ
        </h2>
        {query.data ? (
          <span className="whitespace-nowrap text-meta text-text-secondary">
            {`${query.data.totalElements} giao dịch`}
          </span>
        ) : null}
      </div>

      <div className="space-y-3 border-b border-border-soft pb-4">
        <SegmentedControl
          options={DIRECTION_OPTIONS}
          value={direction}
          onChange={(value) => {
            setDirection(value as DirectionFilter)
            setPage(0)
          }}
          aria-label="Lọc chiều dòng tiền"
        />

        <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] sm:items-end">
          <TextInput
            id="escrow-entries-from"
            label="Từ ngày"
            type="date"
            value={fromDate}
            onChange={(event) => {
              setFromDate(event.target.value)
              setPage(0)
            }}
          />
          <TextInput
            id="escrow-entries-to"
            label="Đến ngày"
            type="date"
            value={toDate}
            onChange={(event) => {
              setToDate(event.target.value)
              setPage(0)
            }}
          />
          {hasFilters ? (
            <Button
              type="button"
              variant="outline"
              onClick={clearFilters}
              className="w-full sm:w-auto"
            >
              <span>Xoá lọc</span>
            </Button>
          ) : null}
        </div>

        {rangeError ? (
          <Banner role="alert" variant="danger">
            {rangeError}
          </Banner>
        ) : null}
      </div>

      {rangeError ? null : query.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title={escrowErrorMessage(query.error)}
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="receipt_long"
          title="Chưa có giao dịch ký quỹ nào"
          description={
            hasFilters
              ? "Không có giao dịch nào khớp bộ lọc đã chọn."
              : "Các khoản khoá cọc, giải ngân và hoàn tiền sẽ hiện tại đây sau khi hợp đồng được kích hoạt."
          }
          actionLabel={hasFilters ? "Xoá lọc" : undefined}
          onAction={hasFilters ? clearFilters : undefined}
        />
      ) : (
        <>
          <ul className="divide-y divide-border-soft">
            {items.map((entry) => {
              const dirMeta = escrowDirectionMeta(entry.direction)
              const contractHref = `/contracts/${encodeURIComponent(entry.contractId)}`
              const milestoneHref = entry.milestoneId
                ? `${contractHref}/milestones/${encodeURIComponent(entry.milestoneId)}`
                : null

              return (
                <li
                  key={entry.entryId}
                  className="grid gap-3 py-4 first:pt-1 last:pb-1 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center"
                >
                  <div className="min-w-0 space-y-1.5">
                    <div className="flex flex-col items-start gap-1.5 sm:flex-row sm:flex-wrap sm:items-center sm:gap-2">
                      <Link
                        to={contractHref}
                        className="whitespace-nowrap font-mono text-h3 font-bold text-primary hover:underline"
                      >
                        {shortContractCode(entry.contractId)}
                      </Link>
                      {entry.productName ? (
                        <span className="text-body-sm font-medium text-text-primary">
                          {entry.productName}
                        </span>
                      ) : null}
                    </div>

                    <div className="flex flex-wrap items-center gap-2">
                      <StatusBadge variant={dirMeta.tone}>
                        {dirMeta.label}
                      </StatusBadge>
                      <span className="text-meta text-text-secondary">
                        {`${escrowEntryTypeLabel(entry.entryType)} · ${escrowFundTypeLabel(entry.fundType)}`}
                      </span>
                    </div>

                    <p className="whitespace-nowrap text-caption text-text-muted">
                      {vietnamTime(entry.createdAt)}
                    </p>
                  </div>

                  <div className="flex flex-col items-start gap-2 sm:items-end">
                    <MoneyDisplay amount={entry.amount} sign={dirMeta.sign} />
                    {milestoneHref ? (
                      <Link
                        to={milestoneHref}
                        className={cn(
                          buttonVariants({ variant: "outline" }),
                          "w-full sm:w-auto"
                        )}
                      >
                        <span>Xem đợt giao</span>
                      </Link>
                    ) : null}
                  </div>
                </li>
              )
            })}
          </ul>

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
  )
}
