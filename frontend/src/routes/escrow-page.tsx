import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { buttonVariants } from "@/shared/ui/button"
import { PageHeader } from "@/shared/ui/page-header"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const FLOW_STEPS = [
  {
    icon: "storefront",
    title: "Bên mua khoá cọc & tiền đợt",
    badge: "Đầu vào",
    tone: "locked" as const,
    body: "Khoá tiền cọc để kích hoạt hợp đồng. Tiền hàng từng đợt được yêu cầu khoá trước ngày giao theo lịch đã ký.",
  },
  {
    icon: "lock",
    title: "Tài khoản bảo chứng trung gian",
    badge: "FBO / sổ cái chỉ ghi thêm",
    tone: "info" as const,
    body: "Tiền nằm ở tài khoản trung lập — không thuộc túi bên nào. Số dư luôn tính lại từ bút toán, không lưu sẵn.",
  },
  {
    icon: "payments",
    title: "Giải ngân hoặc hoàn trả theo quy tắc",
    badge: "Tự động theo cột mốc",
    tone: "success" as const,
    body: "Khi đợt giao đạt điều kiện tất toán, hệ thống giải ngân cho bên bán; phần dư hoặc chế tài xử lý theo phán quyết cuối.",
  },
]

const GUARANTEES = [
  {
    icon: "gavel",
    title: "Cáo buộc không bao giờ trừ tiền",
    body: "Chỉ phán quyết cuối sau cửa sổ phản đối 2 ngày làm việc mới kích hoạt chi trả chế tài hoặc ảnh hưởng uy tín.",
  },
  {
    icon: "receipt_long",
    title: "Đối soát 0 đồng trước khi đóng hợp đồng",
    body: "Mọi hợp đồng chỉ chuyển sang trạng thái kết thúc khi tổng tiền đang khoá về đúng 0 ₫ trên sổ cái.",
  },
  {
    icon: "verified_user",
    title: "Bảo vệ cả người bán lẫn người mua",
    body: "Người bán chắc chắn có tiền chờ sẵn trước khi xuất kho; người mua chỉ thanh toán theo khối lượng và chất lượng thực nhận.",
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

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Tiền đi đâu, ai giữ, khi nào chuyển
        </h2>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {FLOW_STEPS.map((step) => (
            <article
              key={step.title}
              className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-5"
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
