import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { buttonVariants } from "@/shared/ui/button"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const PILLARS = [
  {
    icon: "lock",
    title: "Ký quỹ tự thực thi theo đợt",
    body: "Tiền cọc và tiền hàng từng đợt được khoá sẵn trước khi giao. Xác nhận đạt là giải ngân tự động cho bên bán.",
  },
  {
    icon: "verified",
    title: "Giám định độc lập khi có tranh chấp",
    body: "Không bên nào tự phán chất lượng. Khi bất đồng, đơn vị giám định thứ ba kiểm tra và lập biên bản ký số.",
  },
  {
    icon: "forest",
    title: "Truy xuất vùng trồng & sàng lọc EUDR",
    body: "Mỗi nguồn hàng gắn với lô đất có toạ độ/ranh giới KML và 3 lớp kiểm tra rừng minh bạch cho người mua.",
  },
]

export function HomePage() {
  return (
    <PublicShell header={<PublicHeader />}>
      <title>AgriContract — Giao dịch cà phê theo hợp đồng có ký quỹ</title>

      <section className="space-y-6 rounded-lg border border-border bg-surface p-6 lg:p-10">
        <div className="flex flex-wrap gap-2">
          <StatusBadge variant="locked">Ký quỹ bảo chứng</StatusBadge>
          <StatusBadge variant="success">Sàng lọc vùng trồng EUDR</StatusBadge>
        </div>

        <div className="max-w-3xl space-y-3">
          <h1 className="text-display font-bold text-text-primary">
            Giao dịch cà phê theo hợp đồng có ký quỹ — rõ từng đợt giao, chặt từng đồng tiền
          </h1>
          <p className="text-body text-text-secondary">
            Kết nối hợp tác xã, hộ trồng cà phê Tây Nguyên với nhà thu mua và xuất khẩu.
            Tiền được khoá trước khi giao hàng, giải ngân tự động theo biên bản nghiệm thu.
          </p>
        </div>

        <div className="flex flex-col gap-3 sm:flex-row">
          <Link to="/listings" className={buttonVariants({ size: "lg" })}>
            <span>Khám phá sàn nguồn hàng</span>
          </Link>
          <Link
            to="/register"
            className={buttonVariants({ variant: "outline", size: "lg" })}
          >
            <span>Đăng ký doanh nghiệp</span>
          </Link>
          <Link
            to="/how-it-works"
            className={buttonVariants({ variant: "ghost", size: "lg" })}
          >
            <span>Xem cách hoạt động</span>
          </Link>
        </div>
      </section>

      <section className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile
          label="Cơ chế thanh toán"
          value="100% ký quỹ"
          tone="locked"
          note="Khoá trước khi giao"
        />
        <StatTile
          label="Cửa sổ phản đối"
          value="2 ngày"
          tone="primary"
          note="Làm việc trước chế tài"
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

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Ba trụ cột bảo vệ giao dịch nông sản
        </h2>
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
    </PublicShell>
  )
}
