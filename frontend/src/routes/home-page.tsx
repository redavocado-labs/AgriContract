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

const COMPARISON_OLD = [
  "Thoả thuận miệng hoặc giấy viết tay, dễ bẻ kèo khi giá thị trường biến động.",
  "Bên bán giao hàng trước nhưng phải chờ thanh toán kéo dài, khó thu hồi công nợ.",
  "Tranh chấp độ ẩm, tạp chất không có biên bản cân và đơn vị giám định độc lập.",
  "Thiếu hồ sơ vùng trồng và bằng chứng không phá rừng theo tiêu chuẩn EUDR.",
]

const COMPARISON_NEW = [
  "Điều khoản khoá bằng mã vân tay nội dung và ký xác thực OTP hai bên.",
  "Tiền cọc và tiền từng đợt được khoá bảo chứng trước khi xuất kho.",
  "Cân đo có phiếu cân, ảnh thực địa; tranh chấp chuyển giám định độc lập.",
  "Lô đất gắn toạ độ/KML với 3 lớp sàng lọc rừng minh bạch cho nhà xuất khẩu.",
]

const PILLARS = [
  {
    icon: "lock",
    title: "Ký quỹ tự thực thi theo đợt",
    body: "Tiền cọc và tiền hàng từng đợt được khoá sẵn trong tài khoản trung gian trước khi giao. Xác nhận đạt là giải ngân tự động.",
  },
  {
    icon: "verified",
    title: "Giám định độc lập khi có tranh chấp",
    body: "Không bên nào tự phán chất lượng. Khi bất đồng, đơn vị giám định thứ ba kiểm tra mẫu và ký số biên bản kết luận.",
  },
  {
    icon: "forest",
    title: "Truy xuất vùng trồng & sàng lọc EUDR",
    body: "Mỗi nguồn hàng gắn với lô đất có ranh giới KML hoặc ghim GPS cùng 3 lớp kiểm tra rừng và hồ sơ địa chính tách biệt.",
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

      {/* 1. HERO (FULL WIDTH, NO NESTED CARDS, NO MOCKUP) */}
      <section className="space-y-6 rounded-lg border border-border bg-surface p-6 lg:p-10">
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge variant="locked">Ký quỹ bảo chứng</StatusBadge>
          <StatusBadge variant="success">Sàng lọc vùng trồng EUDR</StatusBadge>
          <span className="text-caption font-semibold text-primary">
            {BRAND_TAGLINE}
          </span>
        </div>

        <div className="max-w-3xl space-y-3">
          <h1 className="text-display font-bold text-text-primary">
            Giao dịch cà phê theo hợp đồng có ký quỹ — rõ từng đợt giao, chặt từng đồng tiền
          </h1>
          <p className="text-body text-text-secondary">
            Kết nối hợp tác xã, hộ trồng cà phê Tây Nguyên với nhà thu mua và xuất khẩu.
            Tiền được khoá trước khi giao hàng, giải ngân tự động theo biên bản nghiệm thu và
            nhật ký bằng chứng bất biến.
          </p>
        </div>

        <div className="flex flex-col gap-3 sm:flex-row">
          <Link to="/listings" className={buttonVariants({ size: "lg" })}>
            <span>Khám phá sàn nguồn hàng</span>
          </Link>
          <Link
            to={authenticated ? roleHomeHref(roles) : "/register"}
            className={buttonVariants({ variant: "outline", size: "lg" })}
          >
            <span>{authenticated ? "Vào không gian làm việc" : "Đăng ký doanh nghiệp"}</span>
          </Link>
          <Link
            to="/how-it-works"
            className={buttonVariants({ variant: "ghost", size: "lg" })}
          >
            <span>Xem cách hoạt động</span>
          </Link>
        </div>
      </section>

      {/* 2. 4 EQUAL-WIDTH PLATFORM GUARANTEES */}
      <section className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile label="Cơ chế tiền" value="100% ký quỹ" tone="locked" note="Khoá trước khi giao" />
        <StatTile label="Cửa sổ phản đối" value="2 ngày" tone="primary" note="Ngày làm việc" />
        <StatTile label="Giám định độc lập" value="2 cấp" note="Level 1.5 & Level 2" />
        <StatTile label="Nhật ký bằng chứng" value="Bất biến" tone="ok" note="Kiểm toán toàn chuỗi" />
      </section>

      {/* 3. LIVE COFFEE REFERENCE PRICES */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-0.5">
            <h2 className="text-h2 font-bold text-text-primary">
              Giá cà phê tham khảo Tây Nguyên
            </h2>
            <p className="text-caption text-text-secondary">
              Cập nhật trực tiếp từ hệ thống, sắp xếp từ cao đến thấp theo tỉnh.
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
            Chưa có dữ liệu giá tham khảo hôm nay. Xem chi tiết theo từng tỉnh tại{" "}
            <Link to="/prices" className="font-semibold text-primary hover:underline">
              Bảng giá tham khảo
            </Link>
            .
          </div>
        )}
      </section>

      {/* 4. COMPARISON & 3 PILLARS */}
      <section className="space-y-6">
        <div className="space-y-1">
          <h2 className="text-h2 font-bold text-text-primary">
            Vì sao các bên chọn ký quỹ thay vì giao dịch miệng?
          </h2>
          <p className="text-meta text-text-secondary">
            Chuẩn hoá quy trình giao nhận giúp giảm tranh chấp khi giá cà phê biến động mạnh.
          </p>
        </div>

        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          <article className="space-y-3 rounded-lg border border-border bg-surface p-6">
            <StatusBadge variant="neutral">Cách làm truyền thống</StatusBadge>
            <h3 className="text-h3 font-bold text-text-primary">
              Rủi ro bẻ kèo &amp; thiếu bằng chứng
            </h3>
            <ul className="space-y-2 text-meta text-text-secondary">
              {COMPARISON_OLD.map((line) => (
                <li key={line} className="flex items-start gap-2">
                  <span className="ms text-lg text-danger">close</span>
                  <span>{line}</span>
                </li>
              ))}
            </ul>
          </article>

          <article className="space-y-3 rounded-lg border border-primary bg-surface p-6">
            <StatusBadge variant="success">Trên AgriContract</StatusBadge>
            <h3 className="text-h3 font-bold text-text-primary">
              Khoá tiền trước · Bằng chứng từng đợt
            </h3>
            <ul className="space-y-2 text-meta text-text-secondary">
              {COMPARISON_NEW.map((line) => (
                <li key={line} className="flex items-start gap-2">
                  <span className="ms text-lg text-success">check_circle</span>
                  <span>{line}</span>
                </li>
              ))}
            </ul>
          </article>
        </div>

        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {PILLARS.map((pillar) => (
            <article
              key={pillar.title}
              className="space-y-3 rounded-lg border border-border bg-surface p-6"
            >
              <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                <span className="ms text-2xl">{pillar.icon}</span>
              </span>
              <h3 className="text-h3 font-bold text-text-primary">
                {pillar.title}
              </h3>
              <p className="text-meta text-text-secondary">{pillar.body}</p>
            </article>
          ))}
        </div>
      </section>

      {/* 5. 4-STEP LIFECYCLE OVERVIEW */}
      <section className="space-y-4 rounded-lg border border-border bg-surface p-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-1">
            <h2 className="text-h2 font-bold text-text-primary">
              Quy trình giao dịch khép kín
            </h2>
            <p className="text-meta text-text-secondary">
              Từ lúc gửi đề nghị đến khi giải ngân đều có dấu vết xác thực.
            </p>
          </div>
          <Link
            to="/how-it-works"
            className="text-meta font-semibold text-primary hover:underline"
          >
            Xem chi tiết 6 bước tương tác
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

      {/* 6. FEATURED LIVE LISTINGS */}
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
              <ListingCard
                key={listing.listingId}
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
            ))}
          </div>
        </section>
      ) : null}

      {/* 7. DUAL-ROLE FINAL CTA */}
      <section className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="flex flex-col justify-between gap-4 rounded-lg border border-border bg-surface p-6">
          <div className="space-y-2">
            <StatusBadge variant="info">Dành cho bên mua &amp; xuất khẩu</StatusBadge>
            <h2 className="text-h2 font-bold text-text-primary">
              Tìm nguồn cà phê đạt chuẩn, khoá nguồn theo đợt
            </h2>
            <p className="text-meta text-text-secondary">
              Xem uy tín bên bán, đối chiếu vùng trồng và báo giá thử trước khi gửi đề nghị hợp đồng.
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

        <div className="flex flex-col justify-between gap-4 rounded-lg border border-border bg-surface p-6">
          <div className="space-y-2">
            <StatusBadge variant="success">Dành cho HTX &amp; người bán</StatusBadge>
            <h2 className="text-h2 font-bold text-text-primary">
              Bán theo hợp đồng chắc tiền, giải ngân từng đợt
            </h2>
            <p className="text-meta text-text-secondary">
              Đăng ký doanh nghiệp hoặc hộ kinh doanh, nhập lô đất KML/GPS và mở bán an toàn.
            </p>
          </div>
          <div>
            <Link
              to={authenticated ? roleHomeHref(roles) : "/register"}
              className={buttonVariants({ variant: "outline", size: "lg" })}
            >
              <span>{authenticated ? "Vào không gian làm việc" : "Đăng ký mở bán ngay"}</span>
            </Link>
          </div>
        </div>
      </section>
    </PublicShell>
  )
}
