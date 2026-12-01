import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const FLOW_STEPS = [
  {
    icon: "storefront",
    title: "Bên mua khoá cọc & tiền đợt",
    badge: "Đầu vào",
    tone: "locked" as const,
    body: "Khoá tiền cọc để kích hoạt hợp đồng sau khi đủ 2 chữ ký. Tiền hàng từng đợt được yêu cầu khoá trước ngày giao theo lịch đã ký.",
  },
  {
    icon: "lock",
    title: "Tài khoản bảo chứng trung gian",
    badge: "FBO / sổ cái chỉ ghi thêm",
    tone: "info" as const,
    body: "Tiền nằm ở tài khoản trung lập — không thuộc túi bên nào. Sổ cái chỉ ghi thêm bút toán; số dư luôn được tính lại từ sổ cái.",
  },
  {
    icon: "payments",
    title: "Giải ngân hoặc hoàn trả theo quy tắc",
    badge: "Tự động theo cột mốc",
    tone: "success" as const,
    body: "Khi đợt giao đạt điều kiện tất toán, hệ thống giải ngân cho bên bán; phần dư hoặc chế tài chỉ xử lý sau phán quyết cuối.",
  },
]

const SCENARIOS = [
  {
    title: "Đợt giao đạt chuẩn (tất toán sạch)",
    badge: "Phổ biến nhất",
    tone: "success" as const,
    detail: "Bên mua xác nhận hàng đạt → giải ngân 100% giá trị thực giao cho bên bán; hoàn lại phần chênh lệch (nếu có) về cho bên mua.",
  },
  {
    title: "Có tranh chấp chất lượng / khối lượng",
    badge: "Giám định độc lập",
    tone: "warning" as const,
    detail: "Tiền giữ nguyên trong tài khoản bảo chứng tới khi hai bên thoả thuận hoặc có phán quyết cuối cùng từ Trọng tài sau cửa sổ phản đối 2 ngày làm việc.",
  },
  {
    title: "Bất khả kháng được chấp thuận",
    badge: "Không phạt, không trừ uy tín",
    tone: "info" as const,
    detail: "Hoàn trả phần tiền đã khoá của đợt cho bên mua, không áp dụng chế tài phạt và không ảnh hưởng điểm uy tín của hai bên.",
  },
  {
    title: "Lỗi khoá tiền đợt (Funding Failure)",
    badge: "Có thời hạn khắc phục",
    tone: "danger" as const,
    detail: "Hệ thống tự thử khoá lại 3 lần và mở hạn khắc phục cho bên mua. Quá hạn khắc phục mới quy lỗi theo quy định hợp đồng.",
  },
]

const GUARANTEES = [
  {
    icon: "gavel",
    title: "Cáo buộc không bao giờ trừ tiền",
    body: "Chỉ phán quyết cuối (AttributionDecision) sau cửa sổ phản đối 2 ngày làm việc mới kích hoạt lệnh chi trả chế tài hoặc ảnh hưởng uy tín.",
  },
  {
    icon: "receipt_long",
    title: "Đối soát 0 ₫ trước khi đóng hợp đồng",
    body: "Mọi trạng thái kết thúc (Hoàn tất, Chấm dứt, Thay thế) chỉ được chốt sau khi tổng tiền đang khoá của hợp đồng về đúng 0 ₫ trên sổ cái.",
  },
  {
    icon: "verified_user",
    title: "Sao kê minh bạch từng bút toán",
    body: "Mỗi lệnh khoá, giải ngân, hoàn tiền và phạt đều có mã giao dịch, mốc thời gian giờ Việt Nam và có thể xuất sao kê đối chiếu.",
  },
]

export function EscrowPage() {
  return (
    <PublicShell header={<PublicHeader />}>
      <title>Về ký quỹ — AgriContract</title>

      <PageHeader
        badges={[<StatusBadge key="1" variant="locked">Ký quỹ bảo chứng</StatusBadge>]}
        title="Ký quỹ tự thực thi là gì?"
        subtitle="Tiền được khoá trước khi giao hàng và giải ngân tự động theo từng đợt. Không bên nào rút được ngoài quy tắc đã ký."
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile label="Nguyên tắc sổ cái" value="Chỉ ghi thêm" tone="locked" note="Không sửa/xoá bút toán" />
        <StatTile label="Điều kiện đóng HĐ" value="0 ₫ đang khoá" tone="ok" note="Đối soát bắt buộc" />
        <StatTile label="Thử khoá tiền đợt" value="3 lần" note="Trước khi mở hạn khắc phục" />
        <StatTile label="Phản đối chế tài" value="2 ngày" tone="warn" note="Ngày làm việc" />
      </div>

      {/* MONEY FLOW */}
      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Tiền đi đâu, ai giữ, khi nào chuyển
        </h2>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {FLOW_STEPS.map((step) => (
            <article
              key={step.title}
              className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-6"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="flex size-10 items-center justify-center rounded-md bg-primary-tint text-primary">
                  <span className="ms text-2xl">{step.icon}</span>
                </span>
                <StatusBadge variant={step.tone}>{step.badge}</StatusBadge>
              </div>
              <h3 className="text-h3 font-bold text-text-primary">{step.title}</h3>
              <p className="text-meta text-text-secondary">{step.body}</p>
            </article>
          ))}
        </div>
      </section>

      {/* CONCRETE EXAMPLE */}
      <section className="grid grid-cols-1 gap-6 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:items-center">
        <div className="space-y-3">
          <StatusBadge variant="locked">Ví dụ minh hoạ</StatusBadge>
          <h2 className="text-h2 font-bold text-text-primary">
            Một hợp đồng 12.000 kg chia 3 đợt giao được khoá tiền ra sao?
          </h2>
          <p className="text-meta text-text-secondary">
            Bên mua không phải khoá cùng lúc 100% giá trị cả hợp đồng ngay ngày đầu. Khi ký chỉ
            khoá tiền cọc kích hoạt; tiền hàng từng đợt được khoá theo lịch trước ngày giao của
            đợt đó và giải ngân ngay khi đợt hoàn tất.
          </p>
        </div>
        <KeyValueList
          items={[
            {
              label: "Tổng giá trị (12.000 kg × 118.900 ₫)",
              value: <MoneyDisplay amount={1_426_800_000} sign="neutral" />,
              tone: "primary",
            },
            {
              label: "Cọc kích hoạt hợp đồng (10 %)",
              value: <MoneyDisplay amount={142_680_000} sign="neutral" />,
              tone: "locked",
            },
            {
              label: "Tiền khoá mỗi đợt (4.000 kg)",
              value: <MoneyDisplay amount={475_600_000} sign="neutral" />,
            },
            {
              label: "Trả cọc sau khi xong đợt cuối",
              value: "Hoàn đủ về 0 ₫",
              tone: "ok",
            },
          ]}
        />
      </section>

      {/* 4 SCENARIOS */}
      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          4 tình huống xử lý tiền trên thực tế
        </h2>
        <div className="grid grid-cols-1 gap-6 md:grid-cols-2">
          {SCENARIOS.map((item) => (
            <article
              key={item.title}
              className="space-y-2 rounded-lg border border-border bg-surface p-5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h3 className="text-h3 font-bold text-text-primary">{item.title}</h3>
                <StatusBadge variant={item.tone}>{item.badge}</StatusBadge>
              </div>
              <p className="text-meta text-text-secondary">{item.detail}</p>
            </article>
          ))}
        </div>
      </section>

      <Banner variant="locked">
        Ký hợp đồng (SIGNED) chưa đồng nghĩa kích hoạt (ACTIVE). Hệ thống chỉ kích hoạt khi
        xác nhận tiền cọc đã khoá thành công trên ngân hàng.
      </Banner>

      {/* 3 GUARANTEES */}
      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Ba nguyên tắc khoá rủi ro
        </h2>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {GUARANTEES.map((item) => (
            <article
              key={item.title}
              className="space-y-2 rounded-lg border border-border bg-surface p-5"
            >
              <span className="ms text-2xl text-primary">{item.icon}</span>
              <h3 className="text-h3 font-bold text-text-primary">{item.title}</h3>
              <p className="text-meta text-text-secondary">{item.body}</p>
            </article>
          ))}
        </div>
      </section>

      {/* FINAL CTA */}
      <section className="flex flex-col items-start justify-between gap-4 rounded-lg border border-border bg-surface p-6 sm:flex-row sm:items-center">
        <div className="space-y-1">
          <h2 className="text-h2 font-bold text-text-primary">
            Sẵn sàng giao dịch an toàn hơn?
          </h2>
          <p className="text-meta text-text-secondary">
            Xem nguồn hàng đang mở bán hoặc đăng ký tài khoản doanh nghiệp.
          </p>
        </div>
        <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
          <Link to="/listings" className={buttonVariants({ size: "lg" })}>
            <span>Xem sàn nguồn hàng</span>
          </Link>
          <Link
            to="/register"
            className={buttonVariants({ variant: "outline", size: "lg" })}
          >
            <span>Đăng ký doanh nghiệp</span>
          </Link>
        </div>
      </section>
    </PublicShell>
  )
}
