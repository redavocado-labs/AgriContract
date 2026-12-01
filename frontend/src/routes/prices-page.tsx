import { useState } from "react"
import { useQuery } from "@tanstack/react-query"

import {
  getPriceItems,
  getPriceQuote,
} from "@/features/listings/api/public-catalog"
import { parseApiError } from "@/shared/api/errors"
import { PublicShell } from "@/shared/layout"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const PROVINCES = [
  { slug: "dak-lak", label: "Đắk Lắk" },
  { slug: "lam-dong", label: "Lâm Đồng" },
  { slug: "dak-nong", label: "Đắk Nông" },
  { slug: "gia-lai", label: "Gia Lai" },
]

const dateTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
})
const date = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
})

export function PricesPage() {
  const [province, setProvince] = useState("dak-lak")
  const [selectedItem, setSelectedItem] = useState("")
  const items = useQuery({
    queryKey: ["price-items", province],
    queryFn: ({ signal }) => getPriceItems(province, signal),
    retry: false,
  })
  const activeItem =
    items.data?.find((item) => item.itemSlug === selectedItem) ??
    items.data?.[0]
  const itemSlug = activeItem?.itemSlug ?? ""
  const quote = useQuery({
    queryKey: ["price-quote", province, itemSlug],
    queryFn: ({ signal }) => getPriceQuote(province, itemSlug, signal),
    enabled: Boolean(itemSlug),
    retry: false,
  })
  const failure = quote.isError ? parseApiError(quote.error) : undefined
  const missingQuote =
    failure?.status === 404 && failure.code === "PRICE_NOT_FOUND"

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Bảng giá tham khảo — AgriContract</title>

      <PageHeader
        title="Bảng giá tham khảo"
        subtitle="Giá tham khảo cho cà phê. Giá giao dịch do hai bên thỏa thuận trong hợp đồng."
      />

      <div className="flex flex-wrap gap-4 rounded-lg border border-border bg-surface p-5">
        <label className="flex flex-wrap items-center gap-2 text-body-sm font-semibold text-text-primary">
          <span>Tỉnh</span>
          <select
            className="h-11 rounded-md border border-border-strong bg-surface px-3 text-body text-text-primary"
            value={province}
            onChange={(event) => {
              setProvince(event.target.value)
              setSelectedItem("")
            }}
          >
            {PROVINCES.map(({ slug, label }) => (
              <option key={slug} value={slug}>
                {label}
              </option>
            ))}
          </select>
        </label>
        {items.isSuccess && items.data.length > 0 ? (
          <label className="flex flex-wrap items-center gap-2 text-body-sm font-semibold text-text-primary">
            <span>Mặt hàng</span>
            <select
              className="h-11 max-w-full rounded-md border border-border-strong bg-surface px-3 text-body text-text-primary"
              value={itemSlug}
              onChange={(event) => setSelectedItem(event.target.value)}
            >
              {items.data.map((item) => (
                <option key={item.itemSlug} value={item.itemSlug}>
                  {item.itemName}
                </option>
              ))}
            </select>
          </label>
        ) : null}
      </div>

      {items.isPending ? (
        <div role="status" aria-label="Đang tải mặt hàng của tỉnh">
          <Skeleton className="h-32" />
        </div>
      ) : null}

      {items.isError ? (
        <ErrorState
          error={items.error}
          title="Chưa tải được mặt hàng"
          description="Vui lòng thử lại để tải danh sách mặt hàng."
          onRetry={() => void items.refetch()}
        />
      ) : null}

      {items.isSuccess && !activeItem ? (
        <EmptyState
          title="Chưa có giá cho tỉnh này"
          description="Chọn tỉnh khác để xem giá đã được ghi nhận."
        />
      ) : null}

      {items.isSuccess && activeItem && quote.isPending ? (
        <div role="status" aria-label="Đang tải giá tham khảo">
          <Skeleton className="h-44" />
        </div>
      ) : null}

      {items.isSuccess && activeItem && missingQuote ? (
        <EmptyState
          title="Chưa có giá cho mặt hàng này"
          description="Hệ thống chưa tìm thấy báo giá cho lựa chọn hiện tại."
        />
      ) : null}

      {items.isSuccess && activeItem && quote.isError && !missingQuote ? (
        <ErrorState
          error={quote.error}
          title="Chưa tải được giá tham khảo"
          description="Vui lòng thử lại để cập nhật báo giá."
          onRetry={() => void quote.refetch()}
        />
      ) : null}

      {items.isSuccess && quote.isSuccess ? (
        <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
          <h2 className="text-h2 font-bold text-text-primary">
            {`${quote.data.itemName} · ${quote.data.province}`}
          </h2>
          <div className="flex flex-wrap items-center gap-3">
            <MoneyDisplay
              amount={quote.data.price}
              unit="₫/kg"
              emphasis="large"
            />
            {quote.data.stale ? (
              <StatusBadge variant="warning">Giá này đã cũ</StatusBadge>
            ) : null}
          </div>
          <KeyValueList
            items={[
              {
                label: "Nguồn",
                value:
                  quote.data.source === "VNSAT_SCRAPE"
                    ? "VNSAT"
                    : quote.data.referenceSource || "Điều phối viên nhập",
              },
              {
                label: "Ngày ghi nhận giá",
                value: (
                  <time dateTime={quote.data.capturedAt}>
                    {date.format(new Date(quote.data.capturedAt))}
                  </time>
                ),
              },
              {
                label: "Hệ thống cập nhật",
                value: (
                  <time dateTime={quote.data.ingestedAt}>
                    {dateTime.format(new Date(quote.data.ingestedAt))}
                  </time>
                ),
              },
            ]}
          />
        </section>
      ) : null}
    </PublicShell>
  )
}
