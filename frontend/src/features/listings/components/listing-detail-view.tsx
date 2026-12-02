import { lazy, Suspense } from "react"
import { Link } from "react-router-dom"

import { useOrganizationPermissions } from "@/features/organization"
import {
  formatHectares,
  geoRiskLabel,
  verificationLevelLabel,
} from "@/features/plots"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Listing, ListingPlot } from "../api/listings"
import {
  canReserveListing,
  listingPriceUnit,
  listingQuantity,
  listingStatusLabel,
  listingStatusVariant,
  regionCoordinates,
} from "../presentation"

const PlotMap = lazy(() =>
  import("@/features/plots").then((module) => ({ default: module.PlotMap }))
)

const UNKNOWN_TEXT = "Chưa có thông tin"

const reviewOutcomeLabel: Record<
  NonNullable<ListingPlot["reviewOutcome"]>,
  { text: string; variant: "warning" | "success" | "danger" }
> = {
  UNDER_REVIEW: { text: "Đang được Điều phối viên xem xét", variant: "warning" },
  ACCEPTED: { text: "Điều phối viên đã xem xét", variant: "success" },
  RISK_CONFIRMED: { text: "Điều phối viên đã xác nhận rủi ro", variant: "danger" },
}

function OfferAction({
  listing,
  createEnabled,
}: {
  listing: Listing
  createEnabled: boolean
}) {
  const { authenticated, roles, userId } = useAuthStore()
  const { canCreateOrSign, profile } = useOrganizationPermissions()

  if (!createEnabled || !canReserveListing(listing)) {
    return (
      <Banner variant="info">
        Nguồn hàng này hiện chưa nhận đề nghị hợp đồng.
      </Banner>
    )
  }
  if (!authenticated) {
    return (
      <div className="flex flex-col gap-2">
        <Link
          to="/login"
          className={buttonVariants({ size: "lg", fullWidth: true })}
        >
          <span>Đăng nhập để gửi đề nghị</span>
        </Link>
        <Link
          to="/register"
          className={buttonVariants({ variant: "outline", fullWidth: true })}
        >
          <span>Đăng ký doanh nghiệp</span>
        </Link>
      </div>
    )
  }
  if (!roles.includes("BUYER") || userId === listing.sellerId) {
    return (
      <Banner variant="info">
        Chỉ bên mua mới có thể gửi đề nghị cho nguồn hàng này.
      </Banner>
    )
  }
  if (profile.isFetching) {
    return <p role="status">Đang kiểm tra hồ sơ doanh nghiệp…</p>
  }
  if (profile.isError) {
    return (
      <Banner
        variant="warning"
        role="alert"
        actionLabel="Thử lại"
        onAction={() => void profile.refetch()}
      >
        Chưa kiểm tra được hồ sơ doanh nghiệp.
      </Banner>
    )
  }
  if (!canCreateOrSign) {
    return (
      <div className="space-y-2">
        <Banner variant="warning">
          Cần hồ sơ doanh nghiệp đã xác minh để gửi đề nghị.
        </Banner>
        <Link
          to="/account"
          className="text-meta font-semibold text-primary hover:underline"
        >
          Xem hồ sơ doanh nghiệp
        </Link>
      </div>
    )
  }
  return (
    <Link
      to={`/contracts/new?listingId=${encodeURIComponent(listing.listingId)}`}
      className={buttonVariants({ size: "lg", fullWidth: true })}
    >
      <span>Gửi đề nghị</span>
    </Link>
  )
}

function ListingPlots({ plots }: { plots: ListingPlot[] }) {
  if (!plots.length) {
    return (
      <p className="text-meta text-text-secondary">
        Nguồn hàng này chưa khai báo vùng trồng.
      </p>
    )
  }
  const total = plots.reduce((sum, plot) => sum + (plot.areaHectares ?? 0), 0)
  return (
    <div className="space-y-3">
      <p className="text-meta text-text-secondary">
        {`${plots.length} lô, tổng diện tích khai báo ${formatHectares(total)}.`}
      </p>
      <ul className="divide-y divide-border-soft rounded-lg border border-border bg-surface">
        {plots.map((plot) => (
          <li key={plot.registryEntryId} className="space-y-2 px-5 py-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-h3 font-bold text-text-primary">
                {plot.householdLabel}
              </span>
              <span className="text-meta text-text-secondary whitespace-nowrap">
                {`${formatHectares(plot.areaHectares)}${
                  plot.geometryType === "POLYGON"
                    ? " · Ranh giới lô"
                    : " khai báo · Điểm định vị"
                }`}
              </span>
            </div>
            <div className="flex flex-wrap gap-2">
              <StatusBadge
                variant={
                  plot.verificationLevel === "CADASTRAL_BACKED"
                    ? "success"
                    : "neutral"
                }
              >
                {verificationLevelLabel[plot.verificationLevel]}
              </StatusBadge>
              <StatusBadge
                variant={
                  plot.geoRiskLevel === "HIGH_RISK"
                    ? "danger"
                    : plot.geoRiskLevel === "LOW_RISK"
                      ? "success"
                      : "neutral"
                }
              >
                {plot.geoRiskLevel
                  ? geoRiskLabel[plot.geoRiskLevel]
                  : "Chưa đánh giá rủi ro rừng"}
              </StatusBadge>
              {plot.fieldPhotoVerified ? (
                <StatusBadge variant="success">
                  Đã xác minh bằng ảnh thực địa
                </StatusBadge>
              ) : null}
              {plot.reviewOutcome ? (
                <StatusBadge
                  variant={reviewOutcomeLabel[plot.reviewOutcome].variant}
                >
                  {reviewOutcomeLabel[plot.reviewOutcome].text}
                </StatusBadge>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
    </div>
  )
}

export function ListingDetailView({
  listing,
  createEnabled,
}: {
  listing: Listing
  createEnabled: boolean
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
              <OfferAction listing={listing} createEnabled={createEnabled} />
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
                value: listing.estimatedAvailabilityDate || UNKNOWN_TEXT,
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
                { label: "Độ ẩm", value: `${spec.moisturePercent} %` },
                { label: "Tạp chất", value: `${spec.foreignMatterPercent} %` },
                {
                  label: "Hạt đen, vỡ",
                  value: `${spec.blackBrokenBeansPercent} %`,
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

        <section className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">Vùng trồng</h2>
          {listing.regionText ||
          listing.warehouseLocation ||
          (listing.plots?.length ?? 0) > 0 ? (
            <div className="rounded-lg border border-border bg-surface p-5">
              <Suspense fallback={<Skeleton className="h-80" />}>
                <PlotMap
                  plot={{
                    registryEntryId: listing.listingId,
                    sellerId: listing.sellerId,
                    householdLabel: regionCoordinates(
                      listing.regionText,
                      listing.warehouseLocation
                    ).label,
                    geometryType: "POINT",
                    areaHectares: null,
                    geometry: {
                      type: "Point",
                      coordinates: regionCoordinates(
                        listing.regionText,
                        listing.warehouseLocation
                      ).coordinates,
                    },
                  }}
                  others={[]}
                  pointZoom={10}
                  caption="Bản đồ hiển thị vị trí theo vùng nguyên liệu; ranh giới chi tiết từng lô nằm trong gói truy xuất khi ký hợp đồng."
                />
              </Suspense>
            </div>
          ) : null}
          <ListingPlots plots={listing.plots ?? []} />
        </section>
      </TwoColumn>
    </div>
  )
}
