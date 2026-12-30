import { FactGrid } from "@/shared/ui/fact-grid"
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
  isShowableProductImage,
  listingPriceUnit,
  listingQuantity,
  listingStatusLabel,
  listingStatusVariant,
} from "../presentation"
import { useIsOwnListing } from "../hooks/use-own-listing"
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
  const isOwn = useIsOwnListing()(listing)
  const spec = listing.declaredQualitySpec
  const title = listing.productName ?? "Nguồn hàng"
  // an uploaded image answers 404 until its virus scan passes; leave it out rather than show a broken picture
  const [broken, setBroken] = useState<string[]>([])
  const images = (listing.imageUrls ?? []).filter(
    (url) => isShowableProductImage(url) && !broken.includes(url)
  )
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
          ...(isOwn
            ? [
                <StatusBadge key="own" variant="info">
                  Của tổ chức bạn
                </StatusBadge>,
              ]
            : []),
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
        asideFirstOnMobile
        aside={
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
              {isOwn ? null : (
                <ListingOfferAction
                  listing={listing}
                  createEnabled={createEnabled}
                />
              )}
              <div className="flex flex-wrap gap-x-5 gap-y-2 text-meta font-semibold text-primary">
                <Link
                  to={`/reputation/${encodeURIComponent(listing.sellerId)}`}
                  className="hover:underline"
                >
                  Xem uy tín bên bán
                </Link>
                <Link to="/prices" className="hover:underline">
                  Xem bảng giá tham khảo
                </Link>
              </div>
            </section>
        }
      >
        {cover ? (
          <section aria-label="Ảnh sản phẩm" className="space-y-2">
            <div className="overflow-hidden rounded-lg border border-border bg-surface-muted">
              <img
                src={cover}
                onError={() => setBroken((prev) => [...prev, cover])}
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
                      onError={() => setBroken((prev) => [...prev, url])}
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

        <FactGrid aria-label="Thông số chính" columns={3} items={quickFacts} />

        <section className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Chất lượng do bên bán khai báo
          </h2>
          {spec ? (
            <FactGrid
              items={[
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
              ]}
            />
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
