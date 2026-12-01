import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { PageHeader } from "@/shared/ui/page-header"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { PublicHeader } from "./layouts/public-header"

const STEPS = [
  {
    num: "01",
    icon: "forum",
    role: "Bên mua & Bên bán",
    title: "Thoả thuận điều khoản",
    body: "Hai bên đàm phán khối lượng, đơn giá, lịch chia đợt, tiêu chuẩn chất lượng (độ ẩm, tạp chất, hạt đen vỡ) và mức phạt vi phạm. Mỗi lần chỉnh sửa sinh một mã vân tay nội dung mới.",
    evidence: "Mã vân tay điều khoản (SHA-256) lưu bất biến",
  },
  {
    num: "02",
    icon: "lock",
    role: "Hai bên + Ngân hàng",
    title: "Ký OTP & khoá cọc kích hoạt",
    body: "Cả hai bên ký xác thực bằng OTP trên đúng cùng một mã vân tay. Hợp đồng chỉ chuyển sang Đang thực hiện sau khi tiền cọc được khoá thành công vào tài khoản bảo chứng.",
    evidence: "Chữ ký OTP + bút toán khoá cọc trên sổ cái",
  },
  {
    num: "03",
    icon: "local_shipping",
    role: "Bên bán → Bên mua",
    title: "Giao hàng & cân đo từng đợt",
    body: "Trước ngày giao, tiền hàng của đợt được khoá sẵn. Bên bán ghi nhận khối lượng cân thực tế kèm phiếu cân/ảnh hàng; bên mua xác nhận đã nhận hàng tại kho.",
    evidence: "Phiếu cân, ảnh thực địa, lịch sử chỉnh sửa trong 1 giờ",
  },
  {
    num: "04",
    icon: "verified",
    role: "Đơn vị giám định độc lập",
    title: "Giám định khi có bất đồng",
    body: "Nếu bên mua báo vấn đề chất lượng/khối lượng và hai bên không tự thoả thuận được, hệ thống điều phối giám định viên Level 1.5 (và cho phép nâng Level 2 nếu bên bị quy lỗi phản đối).",
    evidence: "Biên bản giám định ký số + mã băm báo cáo",
  },
  {
    num: "05",
    icon: "payments",
    role: "Hệ thống tự động",
    title: "Giải ngân ngay khi đợt hoàn tất",
    body: "Khi đợt giao được xác nhận đạt hoặc có phán quyết cuối sau cửa sổ phản đối 2 ngày làm việc, hệ thống tự động giải ngân đúng phần tiền bên bán được hưởng và hoàn phần dư cho bên mua.",
    evidence: "Lệnh chuyển khoản + đối soát số dư đợt về 0 ₫",
  },
  {
    num: "06",
    icon: "gavel",
    role: "Trọng tài & Kiểm toán",
    title: "Bất khả kháng, chấm dứt & uy tín",
    body: "Trường hợp thiên tai/bất khả kháng hoặc cần thay thế/chấm dứt hợp đồng đều có quy trình riêng minh bạch. Mọi phán quyết đều ghi vào chuỗi kiểm toán chống sửa đổi.",
    evidence: "Chuỗi nhật ký bằng chứng có thể kiểm chứng độc lập",
  },
]

const ROLE_RESPONSIBILITIES = [
  {
    role: "Bên mua",
    badge: "Đặt hàng & khoá tiền",
    tone: "info" as const,
    items: [
      { label: "Trước giao hàng", value: "Ký OTP, khoá cọc & tiền đợt" },
      { label: "Khi nhận hàng", value: "Xác nhận nhận & kiểm tra mẫu" },
      { label: "Nếu phát sinh lỗi", value: "Báo vấn đề có bằng chứng" },
    ],
  },
  {
    role: "Bên bán / HTX",
    badge: "Cung ứng & vùng trồng",
    tone: "success" as const,
    items: [
      { label: "Chuẩn bị nguồn hàng", value: "Khai lô đất KML/GPS & mở tin" },
      { label: "Khi giao đợt", value: "Cân hàng, tải phiếu cân & ảnh" },
      { label: "Nếu gặp thiên tai", value: "Khai bất khả kháng đúng hạn" },
    ],
  },
  {
    role: "Giám định & Trọng tài",
    badge: "Độc lập & công tâm",
    tone: "locked" as const,
    items: [
      { label: "Giám định Level 1.5", value: "Kiểm mẫu mù, không thấy tên bên" },
      { label: "Trọng tài viên", value: "Xét chứng cứ & ra phán quyết" },
      { label: "Cửa sổ phản đối", value: "2 ngày làm việc trước khi trừ tiền" },
    ],
  },
]

export function HowItWorksPage() {
  return (
    <PublicShell header={<PublicHeader />}>
      <title>Cách hoạt động — AgriContract</title>

      <PageHeader
        badges={[<StatusBadge key="1" variant="info">Quy trình 6 bước</StatusBadge>]}
        title="Sáu bước từ lúc bắt tay đến khi tiền về tài khoản"
        subtitle="Mỗi hợp đồng đi qua vòng đời rõ ràng, mỗi bước đều gắn bằng chứng và mốc thời gian cụ thể để không bên nào có thể lật kèo giữa chừng."
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile label="Xác thực ký" value="OTP + Hash" tone="primary" note="Khớp 2 chữ ký" />
        <StatTile label="Cửa sổ sửa cân" value="1 giờ" note="Giữ đủ lịch sử" />
        <StatTile label="Cửa sổ phản đối" value="2 ngày" tone="warn" note="Ngày làm việc" />
        <StatTile label="Chống sửa đổi" value="Audit chain" tone="ok" note="Kiểm chứng toàn chuỗi" />
      </div>

      <section className="rounded-lg border border-border bg-surface p-6">
        <Stepper
          steps={[
            { label: "Thoả thuận" },
            { label: "Ký & khoá cọc" },
            { label: "Giao từng đợt" },
            { label: "Giám định (nếu cần)" },
            { label: "Giải ngân" },
            { label: "Tất toán" },
          ]}
          current={3}
        />
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Chi tiết từng bước trong vòng đời hợp đồng
        </h2>
        <div className="grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
          {STEPS.map((step) => (
            <article
              key={step.num}
              className="flex flex-col justify-between gap-4 rounded-lg border border-border bg-surface p-6"
            >
              <div className="space-y-3">
                <div className="flex items-center justify-between">
                  <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                    <span className="ms text-2xl">{step.icon}</span>
                  </span>
                  <span className="font-mono text-h2 font-bold text-text-muted">
                    {step.num}
                  </span>
                </div>
                <StatusBadge variant="neutral">{step.role}</StatusBadge>
                <h3 className="text-h3 font-bold text-text-primary">{step.title}</h3>
                <p className="text-meta text-text-secondary">{step.body}</p>
              </div>
              <div className="rounded-md bg-surface-subtle px-3 py-2 text-caption text-text-secondary">
                <span className="font-semibold text-text-primary">Bằng chứng: </span>
                {step.evidence}
              </div>
            </article>
          ))}
        </div>
      </section>

      <Banner variant="info">
        Nguyên tắc bất biến: Cáo buộc từ một phía không bao giờ tự động trừ tiền hay khoá uy tín.
        Mọi hậu quả tài chính chỉ chạy sau phán quyết cuối cùng.
      </Banner>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Ai làm gì trên nền tảng?
        </h2>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {ROLE_RESPONSIBILITIES.map((group) => (
            <div key={group.role} className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-h3 font-bold text-text-primary">{group.role}</h3>
                <StatusBadge variant={group.tone}>{group.badge}</StatusBadge>
              </div>
              <KeyValueList items={group.items} />
            </div>
          ))}
        </div>
      </section>

      <section className="flex flex-col items-start justify-between gap-4 rounded-lg border border-border bg-surface p-6 sm:flex-row sm:items-center">
        <div className="space-y-1">
          <h2 className="text-h2 font-bold text-text-primary">
            Muốn xem kỹ cách dòng tiền ký quỹ vận hành?
          </h2>
          <p className="text-meta text-text-secondary">
            Đọc sơ đồ dòng tiền và cơ chế đối soát 0 đồng, hoặc xem ngay nguồn hàng mở bán.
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
