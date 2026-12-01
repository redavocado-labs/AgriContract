import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { buttonVariants } from "@/shared/ui/button"
import { PageHeader } from "@/shared/ui/page-header"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const STEPS = [
  {
    num: "01",
    icon: "forum",
    title: "Thoả thuận điều khoản",
    body: "Hai bên đàm phán khối lượng, giá và mức phạt vi phạm ngay trên nền tảng. Mọi thay đổi đều sinh mã vân tay nội dung mới.",
  },
  {
    num: "02",
    icon: "lock",
    title: "Ký OTP & khoá cọc",
    body: "Ký điện tử xác thực bằng OTP trên cùng mã vân tay. Tiền cọc khoá vào tài khoản trung gian trước khi giao hàng.",
  },
  {
    num: "03",
    icon: "local_shipping",
    title: "Giao hàng theo từng đợt",
    body: "Mỗi đợt giao đều được cân đo, tải phiếu cân và ảnh thực tế làm bằng chứng. Giao đến đâu, ghi nhận đến đó.",
  },
  {
    num: "04",
    icon: "verified",
    title: "Kiểm định độc lập khi cần",
    body: "Khi hai bên không thống nhất về chất lượng hoặc khối lượng, đơn vị giám định độc lập vào cuộc xác nhận bằng biên bản ký số.",
  },
  {
    num: "05",
    icon: "payments",
    title: "Giải ngân ngay khi xác nhận",
    body: "Tiền chuyển cho bên bán tự động ngay khi đợt giao hoàn tất, tính đúng theo số lượng thực giao và kết quả nghiệm thu.",
  },
  {
    num: "06",
    icon: "gavel",
    title: "Phán quyết minh bạch & uy tín",
    body: "Mọi chế tài và khoá uy tín chỉ phát sinh từ phán quyết cuối cùng, có cửa sổ phản đối rõ ràng và nhật ký kiểm toán chống sửa đổi.",
  },
]

export function HowItWorksPage() {
  return (
    <PublicShell header={<PublicHeader />}>
      <title>Cách hoạt động — AgriContract</title>

      <PageHeader
        badges={[<StatusBadge key="1" variant="info">Quy trình 6 bước</StatusBadge>]}
        title="Sáu bước từ lúc bắt tay đến khi tiền về tài khoản"
        subtitle="Mỗi hợp đồng đi qua vòng đời rõ ràng, mọi bước đều có bằng chứng xác thực để hai bên yên tâm thực hiện."
      />

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Vòng đời một hợp đồng, theo đúng thứ tự
        </h2>
        <div className="grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
          {STEPS.map((step) => (
            <article
              key={step.num}
              className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-6"
            >
              <div className="flex items-center justify-between">
                <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                  <span className="ms text-2xl">{step.icon}</span>
                </span>
                <span className="font-mono text-h2 font-bold text-text-muted">
                  {step.num}
                </span>
              </div>
              <h3 className="text-h3 font-bold text-text-primary">{step.title}</h3>
              <p className="text-meta text-text-secondary">{step.body}</p>
            </article>
          ))}
        </div>
      </section>

      <section className="flex flex-col items-start justify-between gap-4 rounded-lg border border-border bg-surface p-6 sm:flex-row sm:items-center">
        <div className="space-y-1">
          <h2 className="text-h2 font-bold text-text-primary">
            Muốn xem kỹ cách tiền được bảo vệ?
          </h2>
          <p className="text-meta text-text-secondary">
            Tìm hiểu cơ chế ký quỹ bảo chứng hoặc duyệt ngay nguồn hàng cà phê.
          </p>
        </div>
        <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
          <Link to="/escrow" className={buttonVariants({ size: "lg" })}>
            <span>Tìm hiểu ký quỹ</span>
          </Link>
          <Link
            to="/listings"
            className={buttonVariants({ variant: "outline", size: "lg" })}
          >
            <span>Xem sàn nguồn hàng</span>
          </Link>
        </div>
      </section>
    </PublicShell>
  )
}
