import { Link } from "react-router-dom"

import { TwoColumn } from "@/shared/layout"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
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
        <section className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Thông tin nguồn hàng
          </h2>
          <KeyValueList
            items={[
              {
                label: "Khối lượng chào bán",
                value: listingQuantity(listing.offeredQuantity),
              },
              {
                label: "Khối lượng khả dụng",
                value: listingQuantity(listing.quantityAvailable),
              },
              {
                label: "Đặt tối thiểu",
                value: listingQuantity(listing.minOrderQuantity),
              },
              {
                label: "Địa điểm kho",
                value: listing.warehouseLocation || UNKNOWN_TEXT,
                wrapValue: true,
              },
              {
                label: "Ngày dự kiến có hàng",
                value: listing.estimatedAvailabilityDate
                  ? vietnamTime(listing.estimatedAvailabilityDate)
                  : UNKNOWN_TEXT,
              },
              {
                label: "Đóng gói",
                value: listing.packagingDeclaration || UNKNOWN_TEXT,
                wrapValue: true,
              },
              { label: "Niên vụ", value: listing.cropYear ?? UNKNOWN_TEXT },
              {
                label: "Mùa thu hoạch",
                value: listing.harvestSeason || UNKNOWN_TEXT,
              },
            ]}
          />
        </section>

        <section className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Chất lượng do bên bán khai báo
          </h2>
          {spec ? (
            <KeyValueList
              items={[
                {
                  label: "Loại cà phê",
                  value: spec.type === "ARABICA" ? "Arabica" : "Robusta",
                },
                { label: "Độ ẩm", value: percent(spec.moisturePercent) },
                { label: "Tạp chất", value: percent(spec.foreignMatterPercent) },
                {
                  label: "Hạt đen, vỡ",
                  value: percent(spec.blackBrokenBeansPercent),
                },
              ]}
            />
          ) : (
            <p className="text-meta text-text-secondary">
              Chưa có khai báo chất lượng.
            </p>
          )}
          {listing.certifications && listing.certifications.length > 0 ? (
            <p className="text-meta text-text-secondary">
              {`Chứng nhận do bên bán khai báo: ${listing.certifications.join(", ")}`}
            </p>
          ) : null}
        </section>

        <ListingTraceabilitySection listing={listing} />
      </TwoColumn>
    </div>
  )
}
