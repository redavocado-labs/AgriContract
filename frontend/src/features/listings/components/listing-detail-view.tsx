import { useState } from "react"
import { Link } from "react-router-dom"

import { TwoColumn } from "@/shared/layout"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Listing } from "../api/listings"
import {
  listingPriceUnit,
  listingQuantity,
  listingStatusLabel,
  listingStatusVariant,
} from "../presentation"
import { ListingOfferAction } from "./listing-offer-action"
import { ListingTraceabilitySection } from "./listing-traceability-section"

const UNKNOWN_TEXT = "Chưa có thông tin"

function percent(value: number | string) {
  return `${Number(value).toLocaleString("vi-VN")} %`
}

export function ListingDetailView({
  listing,
  createEnabled,
  saved = false,
  onToggleSave,
}: {
  listing: Listing
  createEnabled: boolean
  saved?: boolean
  onToggleSave?: () => void
}) {
  const spec = listing.declaredQualitySpec
  const title = listing.productName ?? "Nguồn hàng"
  // Seller-supplied URLs: show https images only, so a listing cannot point the page at an http or data: URL.
  const images = (listing.imageUrls ?? []).filter((url) => url.startsWith("https://"))
  const [activeImage, setActiveImage] = useState(0)
  const cover = images[activeImage] ?? images[0]
  const quickFacts: Array<{
    icon: string
    label: string
    value: string
    note?: string
  }> = [
    {
      icon: "inventory_2",
      label: "Khả dụng",
      value: listingQuantity(listing.quantityAvailable),
      note:
        listing.offeredQuantity != null
          ? `trên ${listingQuantity(listing.offeredQuantity)} chào bán`
          : undefined,
    },
    {
      icon: "scale",
      label: "Đặt tối thiểu",
      value: listingQuantity(listing.minOrderQuantity),
    },
    {
      icon: "eco",
      label: "Niên vụ",
      value: listing.cropYear != null ? String(listing.cropYear) : UNKNOWN_TEXT,
      note: listing.harvestSeason || undefined,
    },
    {
      icon: "calendar_today",
      label: "Có hàng từ",
      value: listing.estimatedAvailabilityDate
        ? vietnamTime(listing.estimatedAvailabilityDate)
        : UNKNOWN_TEXT,
    },
    {
      icon: "domain",
      label: "Kho",
      value: listing.warehouseLocation || UNKNOWN_TEXT,
    },
    {
      icon: "local_shipping",
      label: "Đóng gói",
      value: listing.packagingDeclaration || UNKNOWN_TEXT,
    },
  ]

  return (
    <div className="space-y-6">
      <PageHeader
        crumbs={[
          { label: "Sàn nguồn hàng", to: "/listings" },
          { label: title },
        ]}
        badges={[
          <StatusBadge key="status" variant={listingStatusVariant(listing.status)}>
            {listingStatusLabel(listing.status)}
          </StatusBadge>,
        ]}
        title={title}
        subtitle={listing.regionText ?? undefined}
        action={
          onToggleSave ? (
            <Button
              type="button"
              variant="outline"
              aria-pressed={saved}
              onClick={onToggleSave}
              className={cn(
                saved &&
                  "border-primary bg-primary-tint text-primary hover:bg-primary-tint"
              )}
            >
              <span aria-hidden="true" className="ms text-lg">
                bookmark
              </span>
              <span>{saved ? "Đã lưu" : "Lưu tin"}</span>
            </Button>
          ) : undefined
        }
      />

      <TwoColumn
        asideWidth={384}
        stickyAside
        aside={
          <>
            <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                Giá chào bán
              </h2>
              <div className="text-money-lg font-bold text-text-primary whitespace-nowrap tabular-nums">
                <MoneyDisplay
                  amount={listing.askingUnitPrice}
                  unit={listingPriceUnit(listing.unitOfMeasure)}
                  emphasis="large"
                />
              </div>
              <p className="text-meta text-text-secondary">
                <Link
                  className="font-semibold text-primary hover:underline"
                  to="/prices"
                >
                  Xem bảng giá tham khảo
                </Link>
              </p>
              <ListingOfferAction
                listing={listing}
                createEnabled={createEnabled}
              />
            </section>

            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">Bên bán</h2>
              <Link
                to={`/reputation/${encodeURIComponent(listing.sellerId)}`}
                className="text-meta font-semibold text-primary hover:underline"
              >
                Xem uy tín bên bán
              </Link>
            </section>
          </>
        }
      >
        {cover ? (
          <section aria-label="Ảnh sản phẩm" className="space-y-2">
            <div className="overflow-hidden rounded-lg border border-border bg-surface-muted">
              <img
                src={cover}
                alt={title}
                className="aspect-[16/9] w-full object-cover sm:aspect-[21/9]"
                referrerPolicy="no-referrer"
              />
            </div>
            {images.length > 1 ? (
              <div className="flex gap-2 overflow-x-auto">
                {images.map((url, index) => (
                  <button
                    key={`${index}-${url}`}
                    type="button"
                    aria-label={`Xem ảnh ${index + 1}`}
                    aria-pressed={index === activeImage}
                    onClick={() => setActiveImage(index)}
                    className={
                      index === activeImage
                        ? "size-16 shrink-0 overflow-hidden rounded-md border-2 border-primary"
                        : "size-16 shrink-0 overflow-hidden rounded-md border border-border opacity-80 hover:opacity-100"
                    }
                  >
                    <img
                      src={url}
                      alt=""
                      className="size-full object-cover"
                      loading="lazy"
                      referrerPolicy="no-referrer"
                    />
                  </button>
                ))}
              </div>
            ) : null}
          </section>
        ) : null}

        <section aria-label="Thông số chính" className="grid grid-cols-2 gap-px overflow-hidden rounded-lg border border-border bg-border-soft sm:grid-cols-3">
          {quickFacts.map((fact) => (
            <div
              key={fact.label}
              className="flex min-w-0 gap-3 bg-surface p-4"
            >
              <span className="ms text-xl text-primary" aria-hidden="true">
                {fact.icon}
              </span>
              <div className="min-w-0">
                <div className="text-caption text-text-muted">{fact.label}</div>
                <div
                  className="truncate text-body-sm font-semibold text-text-primary tabular-nums"
                  title={fact.value}
                >
                  {fact.value}
                </div>
                {fact.note ? (
                  <div className="truncate text-caption text-text-secondary">
                    {fact.note}
                  </div>
                ) : null}
              </div>
            </div>
          ))}
        </section>

        <section className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Chất lượng do bên bán khai báo
          </h2>
          {spec ? (
            <div className="grid grid-cols-2 gap-px overflow-hidden rounded-lg border border-border bg-border-soft sm:grid-cols-4">
              {[
                {
                  label: "Loại cà phê",
                  value: spec.type === "ARABICA" ? "Arabica" : "Robusta",
                },
                { label: "Độ ẩm", value: `≤ ${percent(spec.moisturePercent)}` },
                { label: "Tạp chất", value: `≤ ${percent(spec.foreignMatterPercent)}` },
                {
                  label: "Hạt đen, vỡ",
                  value: `≤ ${percent(spec.blackBrokenBeansPercent)}`,
                },
              ].map((item) => (
                <div key={item.label} className="min-w-0 bg-surface p-4">
                  <div className="text-caption text-text-muted">{item.label}</div>
                  <div className="text-body-sm font-semibold text-text-primary tabular-nums">
                    {item.value}
                  </div>
                </div>
              ))}
            </div>
          ) : (
            <p className="text-meta text-text-secondary">
              Chưa có khai báo chất lượng.
            </p>
          )}
          {listing.certifications && listing.certifications.length > 0 ? (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-caption text-text-secondary">
                Chứng nhận:
              </span>
              {listing.certifications.map((cert) => (
                <StatusBadge key={cert} variant="primary">
                  {cert}
                </StatusBadge>
              ))}
            </div>
          ) : null}
        </section>

        <ListingTraceabilitySection listing={listing} />
      </TwoColumn>
    </div>
  )
}
