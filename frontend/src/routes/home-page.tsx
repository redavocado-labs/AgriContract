import { useQuery } from "@tanstack/react-query"
import { Link } from "react-router-dom"

import { ListingCard, PriceStrip } from "@/features/listings"
import { searchMarketplace } from "@/features/listings/api/listings"
import { useRegionalCoffeePrices } from "@/features/listings/hooks/use-reference-prices"
import {
  listingPriceUnit,
  listingStatusLabel,
  listingStatusVariant,
} from "@/features/listings/presentation"
import { PublicShell } from "@/shared/layout"
import { useAuthStore } from "@/shared/auth/auth-store"
import { roleHomeHref } from "@/shared/auth/role-home"
import { BRAND_TAGLINE } from "@/shared/ui/brand-logo"
import { buttonVariants } from "@/shared/ui/button"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { PublicHeader } from "./layouts/public-header"

const PILLARS = [
  {
    icon: "lock",
    title: "Ký quỹ theo từng đợt giao",
    body: "Tiền cọc và tiền hàng được khoá trước khi xuất kho. Xác nhận đạt là giải ngân tự động.",
  },
  {
    icon: "verified",
    title: "Giám định độc lập khi bất đồng",
    body: "Tranh chấp độ ẩm, tạp chất hay khối lượng do đơn vị kiểm định độc lập lấy mẫu và ký số kết luận.",
  },
  {
    icon: "forest",
    title: "Truy xuất vùng trồng EUDR",
    body: "Gắn toạ độ/KML lô đất với 3 lớp sàng lọc rừng và bộ hồ sơ pháp lý tách biệt cho nhà xuất khẩu.",
  },
]

export function HomePage() {
  const { authenticated, roles } = useAuthStore()
  const listingsQuery = useQuery({
    queryKey: ["home-featured-listings"],
    queryFn: ({ signal }) => searchMarketplace(0, undefined, undefined, signal),
    retry: false,
  })
  const pricesQuery = useRegionalCoffeePrices()
  const featured = (listingsQuery.data?.content ?? []).slice(0, 3)
  const regionalPrices = pricesQuery.data ?? []

  return (
    <PublicShell header={<PublicHeader />}>
      <title>AgriContract — Giao dịch cà phê theo hợp đồng có ký quỹ</title>

      <div className="space-y-12">
        {/* 1. HERO WITH EDITORIAL PHOTOGRAPHY */}
        <section className="animate-fade-up grid grid-cols-1 items-center gap-8 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:p-10">
          <div className="space-y-6">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge variant="locked">Ký quỹ bảo chứng</StatusBadge>
              <StatusBadge variant="success">Truy xuất EUDR</StatusBadge>
            </div>

            <div className="space-y-3">
              <p className="text-caption font-semibold text-primary">
                {BRAND_TAGLINE}
              </p>
              <h1 className="text-display font-bold text-text-primary">
                Giao dịch cà phê theo hợp đồng có ký quỹ
              </h1>
              <p className="text-body text-text-secondary">
                Kết nối hợp tác xã Tây Nguyên với nhà thu mua và xuất khẩu — khoá tiền trước khi giao, nghiệm thu rõ từng đợt.
              </p>
            </div>

            <div className="flex flex-col gap-3 sm:flex-row">
              <Link
                to="/listings"
                className={buttonVariants({ size: "lg", className: "transition-transform duration-200 hover:-translate-y-0.5" })}
              >
                <span>Khám phá sàn nguồn hàng</span>
              </Link>
              <Link
                to={authenticated ? roleHomeHref(roles) : "/register"}
                className={buttonVariants({
                  variant: "outline",
                  size: "lg",
                  className: "transition-transform duration-200 hover:-translate-y-0.5",
                })}
              >
                <span>
                  {authenticated
                    ? "Vào không gian làm việc"
                    : "Đăng ký doanh nghiệp"}
                </span>
              </Link>
            </div>
          </div>

          <figure className="group overflow-hidden rounded-lg border border-border-soft bg-surface-subtle">
            <img
              src="/images/hero-coffee-highlands.jpg"
              alt="Hạt cà phê nhân xanh Tây Nguyên và vùng trồng Đắk Lắk buổi sớm"
              className="aspect-video w-full object-cover transition-transform duration-500 group-hover:scale-105"
            />
            <figcaption className="px-4 py-3 text-caption text-text-secondary">
              Nguồn cà phê nhân xanh Tây Nguyên — đối chiếu chất lượng và vùng trồng trước khi ký.
            </figcaption>
          </figure>
        </section>

        {/* 2. 4 COMPACT PLATFORM GUARANTEES */}
        <section className="animate-fade-up-1 grid grid-cols-2 gap-4 lg:grid-cols-4">
          <StatTile
            label="Cơ chế tiền"
            value="100% ký quỹ"
            tone="locked"
            note="Khoá trước khi giao"
          />
          <StatTile
            label="Cửa sổ phản đối"
            value="2 ngày"
            tone="primary"
            note="Ngày làm việc"
          />
          <StatTile
            label="Giám định độc lập"
            value="2 cấp"
            note="Level 1.5 & Level 2"
          />
          <StatTile
            label="Nhật ký bằng chứng"
            value="Bất biến"
            tone="ok"
            note="Kiểm toán toàn chuỗi"
          />
        </section>

        {/* 3. LIVE COFFEE REFERENCE PRICES */}
        <section className="animate-fade-up-2 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-0.5">
              <h2 className="text-h2 font-bold text-text-primary">
                Giá cà phê tham khảo Tây Nguyên
              </h2>
              <p className="text-caption text-text-secondary">
                Cập nhật trực tiếp từ hệ thống theo từng tỉnh.
              </p>
            </div>
            <Link
              to="/prices"
              className="text-meta font-semibold text-primary hover:underline"
            >
              Xem bảng giá chi tiết
            </Link>
          </div>
          {pricesQuery.isPending ? (
            <Skeleton className="h-28" />
          ) : regionalPrices.length > 0 ? (
            <PriceStrip items={regionalPrices} />
          ) : (
            <div className="rounded-lg border border-border bg-surface p-5 text-meta text-text-secondary">
              Chưa có dữ liệu giá tham khảo hôm nay. Xem chi tiết tại{" "}
              <Link
                to="/prices"
                className="font-semibold text-primary hover:underline"
              >
                Bảng giá tham khảo
              </Link>
              .
            </div>
          )}
        </section>

        {/* 4. REAL-WORLD TRADE & 3 PILLARS (VISUAL BREAK) */}
        <section className="animate-fade-up-3 grid grid-cols-1 items-center gap-8 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:p-8">
          <figure className="group overflow-hidden rounded-lg border border-border-soft bg-surface-subtle">
            <img
              src="/images/trade-inspection.jpg"
              alt="Kiểm định mẫu hạt cà phê nhân xanh và đo độ ẩm tại kho hợp tác xã"
              loading="lazy"
              className="aspect-4/3 w-full object-cover transition-transform duration-500 group-hover:scale-105"
            />
          </figure>

          <div className="space-y-6">
            <div className="space-y-1">
              <h2 className="text-h2 font-bold text-text-primary">
                Chặt từ điều khoản ký đến biên bản cân tại kho
              </h2>
              <p className="text-meta text-text-secondary">
                Loại bỏ rủi ro bẻ kèo khi giá biến động và giảm tranh chấp thiếu bằng chứng.
              </p>
            </div>

            <div className="space-y-4">
              {PILLARS.map((pillar) => (
                <div
                  key={pillar.title}
                  className="flex items-start gap-4 rounded-md border border-border-soft bg-surface-subtle p-4 transition-colors duration-200 hover:border-border-strong"
                >
                  <span className="flex size-10 shrink-0 items-center justify-center rounded-md bg-primary-tint text-primary">
                    <span className="ms text-xl">{pillar.icon}</span>
                  </span>
                  <div className="space-y-1">
                    <h3 className="text-h3 font-bold text-text-primary">
                      {pillar.title}
                    </h3>
                    <p className="text-meta text-text-secondary">
                      {pillar.body}
                    </p>
                  </div>
                </div>
              ))}
            </div>

            <div className="flex flex-wrap gap-4 pt-1">
              <Link
                to="/escrow"
                className="text-meta font-semibold text-primary hover:underline"
              >
                Tìm hiểu cơ chế ký quỹ
              </Link>
              <Link
                to="/how-it-works"
                className="text-meta font-semibold text-primary hover:underline"
              >
                Xem quy trình 6 bước
              </Link>
            </div>
          </div>
        </section>

        {/* 5. 4-STEP LIFECYCLE OVERVIEW */}
        <section className="space-y-4 rounded-lg border border-border bg-surface p-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-h2 font-bold text-text-primary">
              Quy trình giao dịch khép kín
            </h2>
            <Link
              to="/how-it-works"
              className="text-meta font-semibold text-primary hover:underline"
            >
              Xem chi tiết
            </Link>
          </div>
          <Stepper
            steps={[
              { label: "Thoả thuận & ký OTP", when: "Khớp mã vân tay" },
              { label: "Khoá cọc bảo chứng", when: "Kích hoạt hợp đồng" },
              { label: "Giao & nghiệm thu", when: "Cân đo theo đợt" },
              { label: "Tự động giải ngân", when: "Đối soát 0 ₫" },
            ]}
            current={4}
          />
        </section>

        {/* 6. FEATURED LIVE LISTINGS (MAX 3) */}
        {featured.length > 0 ? (
          <section className="space-y-4">
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-h2 font-bold text-text-primary">
                Nguồn hàng đang mở bán
              </h2>
              <Link
                to="/listings"
                className="text-meta font-semibold text-primary hover:underline"
              >
                Xem toàn bộ sàn
              </Link>
            </div>
            <div className="space-y-4">
              {featured.map((listing) => (
                <div
                  key={listing.listingId}
                  className="transition-transform duration-200 hover:-translate-y-0.5"
                >
                  <ListingCard
                    id={listing.listingId}
                    title={listing.productName ?? "Nguồn hàng cà phê"}
                    region={listing.regionText}
                    quantityAvailableKg={listing.quantityAvailable ?? 0}
                    minOrderKg={listing.minOrderQuantity}
                    unitPriceVnd={listing.askingUnitPrice}
                    unitLabel={listingPriceUnit(listing.unitOfMeasure)}
                    statusLabel={listingStatusLabel(listing.status)}
                    statusVariant={listingStatusVariant(listing.status)}
                  />
                </div>
              ))}
            </div>
          </section>
        ) : null}

        {/* 7. DUAL-ROLE FINAL CTA */}
        <section className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          <div className="flex flex-col justify-between gap-4 rounded-lg border border-border bg-surface p-6 transition-all duration-200 hover:-translate-y-0.5 hover:border-border-strong">
            <div className="space-y-2">
              <StatusBadge variant="info">Bên mua &amp; xuất khẩu</StatusBadge>
              <h2 className="text-h2 font-bold text-text-primary">
                Tìm nguồn cà phê đạt chuẩn, khoá nguồn theo đợt
              </h2>
              <p className="text-meta text-text-secondary">
                Đối chiếu vùng trồng, xem uy tín bên bán và báo giá thử trước khi gửi đề nghị.
              </p>
            </div>
            <div>
              <Link
                to="/listings"
                className={buttonVariants({ variant: "outline", size: "lg" })}
              >
                <span>Vào sàn nguồn hàng</span>
              </Link>
            </div>
          </div>

          <div className="flex flex-col justify-between gap-4 rounded-lg border border-border bg-surface p-6 transition-all duration-200 hover:-translate-y-0.5 hover:border-border-strong">
            <div className="space-y-2">
              <StatusBadge variant="success">HTX &amp; người bán</StatusBadge>
              <h2 className="text-h2 font-bold text-text-primary">
                Bán theo hợp đồng chắc tiền, giải ngân từng đợt
              </h2>
              <p className="text-meta text-text-secondary">
                Đăng ký tổ chức, nhập lô đất KML/GPS và mở bán với cơ chế bảo chứng tiền hàng.
              </p>
            </div>
            <div>
              <Link
                to={authenticated ? roleHomeHref(roles) : "/register"}
                className={buttonVariants({ variant: "outline", size: "lg" })}
              >
                <span>
                  {authenticated
                    ? "Vào không gian làm việc"
                    : "Đăng ký mở bán ngay"}
                </span>
              </Link>
            </div>
          </div>
        </section>
      </div>
    </PublicShell>
  )
}
