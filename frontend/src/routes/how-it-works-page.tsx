import { useState } from "react"
import { Link } from "react-router-dom"

import { PublicShell, TwoColumn } from "@/shared/layout"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { PageHeader } from "@/shared/ui/page-header"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { PublicHeader } from "./layouts/public-header"

const STEPS = [
  {
    num: "01",
    short: "Thoả thuận",
    icon: "forum",
    role: "Bên mua & Bên bán",
    title: "Thoả thuận điều khoản",
    body: "Hai bên đàm phán khối lượng, đơn giá, lịch chia đợt, tiêu chuẩn chất lượng (độ ẩm, tạp chất, hạt đen vỡ) và mức phạt vi phạm ngay trên nền tảng. Mỗi lần sửa sinh mã vân tay nội dung mới.",
    input: "Đề nghị hợp đồng từ nguồn hàng đang mở bán",
    systemCheck: "Kiểm tra biên chất lượng, khối lượng khả dụng và phiên bản tin bán",
    evidence: "Mã vân tay điều khoản (SHA-256) lưu bất biến",
    outcome: "Hợp đồng ở trạng thái Đang đàm phán (OFFERED / NEGOTIATING)",
  },
  {
    num: "02",
    short: "Ký & khoá cọc",
    icon: "lock",
    role: "Hai bên + Ngân hàng",
    title: "Ký OTP & khoá cọc kích hoạt",
    body: "Cả hai bên ký xác thực bằng OTP trên đúng cùng một mã vân tay. Hợp đồng chỉ chuyển sang Đang thực hiện sau khi tiền cọc được khoá thành công vào tài khoản bảo chứng.",
    input: "Mã OTP xác thực + chấp thuận điều khoản trên cùng mã vân tay",
    systemCheck: "Đối khớp 2 chữ ký cùng hash và xác nhận khoá cọc từ ngân hàng",
    evidence: "Chữ ký OTP + bút toán khoá cọc trên sổ cái",
    outcome: "Đủ 2 chữ ký → Đã ký (SIGNED) → Khoá cọc xong → Đang thực hiện (ACTIVE)",
  },
  {
    num: "03",
    short: "Giao từng đợt",
    icon: "local_shipping",
    role: "Bên bán → Bên mua",
    title: "Giao hàng & cân đo từng đợt",
    body: "Trước ngày giao, tiền hàng của đợt được khoá sẵn. Bên bán ghi nhận khối lượng cân thực tế kèm phiếu cân/ảnh hàng (cho sửa trong 1 giờ, giữ đủ lịch sử); bên mua xác nhận đã nhận hàng.",
    input: "Khối lượng cân thực tế, phiếu cân, ảnh thực địa",
    systemCheck: "Quét an toàn tệp bằng chứng và ghi nhận thời điểm theo giờ VN",
    evidence: "Phiếu cân, ảnh thực địa, lịch sử chỉnh sửa trong 1 giờ",
    outcome: "Đợt chuyển Đang giao → Đã cân → Người mua đã nhận",
  },
  {
    num: "04",
    short: "Giám định",
    icon: "verified",
    role: "Đơn vị giám định độc lập",
    title: "Giám định khi có bất đồng",
    body: "Nếu bên mua báo vấn đề chất lượng/khối lượng và hai bên không tự thoả thuận được, hệ thống điều phối giám định viên Level 1.5 (và cho phép nâng Level 2 nếu bên bị quy lỗi phản đối).",
    input: "Báo vấn đề có bằng chứng hoặc yêu cầu phản đối kết quả 1.5",
    systemCheck: "Phân công giám định viên mù (không thấy tên hai bên, không thấy cáo buộc)",
    evidence: "Biên bản giám định ký số + mã băm báo cáo",
    outcome: "Hồ sơ chuyển Trọng tài duyệt phán quyết trên cơ sở biên bản độc lập",
  },
  {
    num: "05",
    short: "Giải ngân",
    icon: "payments",
    role: "Hệ thống tự động",
    title: "Giải ngân ngay khi đợt hoàn tất",
    body: "Khi đợt giao được xác nhận đạt hoặc có phán quyết cuối sau cửa sổ phản đối 2 ngày làm việc, hệ thống tự động giải ngân đúng phần tiền bên bán được hưởng và hoàn phần dư cho bên mua.",
    input: "Xác nhận hàng đạt hoặc phán quyết cuối cùng đã qua cửa sổ phản đối",
    systemCheck: "Tính toán giải ngân/hoàn trả/chế tài và đối soát số dư đợt về 0 ₫",
    evidence: "Lệnh chuyển khoản + bút toán sổ cái chỉ ghi thêm",
    outcome: "Đợt giao hoàn tất (SETTLED), tiền về tài khoản bên thụ hưởng",
  },
  {
    num: "06",
    short: "Tất toán & uy tín",
    icon: "gavel",
    role: "Trọng tài & Kiểm toán",
    title: "Bất khả kháng, chấm dứt & uy tín",
    body: "Trường hợp thiên tai/bất khả kháng hoặc cần thay thế/chấm dứt hợp đồng đều có quy trình riêng minh bạch. Mọi phán quyết đều ghi vào chuỗi kiểm toán chống sửa đổi.",
    input: "Hồ sơ bất khả kháng, đề nghị chấm dứt/thay thế, hoặc hoàn tất đợt cuối",
    systemCheck: "Đảm bảo tổng tiền đang khoá của hợp đồng về đúng 0 ₫ trước khi đóng",
    evidence: "Chuỗi nhật ký bằng chứng có thể kiểm chứng độc lập",
    outcome: "Hợp đồng đóng sạch và cập nhật điểm uy tín công bằng",
  },
] as const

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
  const [activeIndex, setActiveIndex] = useState(0)
  const [completed, setCompleted] = useState(false)
  const current = STEPS[activeIndex] ?? STEPS[0]

  function selectStep(index: number) {
    setActiveIndex(index)
    setCompleted(false)
  }

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Cách hoạt động — AgriContract</title>

      <PageHeader
        badges={[<StatusBadge key="1" variant="info">Quy trình tương tác 6 bước</StatusBadge>]}
        title="Sáu bước từ lúc bắt tay đến khi tiền về tài khoản"
        subtitle="Bấm vào từng bước bên dưới để xem rõ ai làm gì, hệ thống kiểm tra gì và bằng chứng sinh ra ở mỗi giai đoạn."
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile label="Xác thực ký" value="OTP + Hash" tone="primary" note="Khớp 2 chữ ký" />
        <StatTile label="Cửa sổ sửa cân" value="1 giờ" note="Giữ đủ lịch sử" />
        <StatTile label="Cửa sổ phản đối" value="2 ngày" tone="warn" note="Ngày làm việc" />
        <StatTile label="Chống sửa đổi" value="Audit chain" tone="ok" note="Kiểm chứng toàn chuỗi" />
      </div>

      {/* INTERACTIVE STEP BAR + LIVE STEPPER */}
      <section className="space-y-5 rounded-lg border border-border bg-surface p-6">
        <div
          role="tablist"
          aria-label="Chọn bước trong vòng đời hợp đồng"
          className="no-scrollbar flex gap-2 overflow-x-auto pb-1"
        >
          {STEPS.map((step, index) => {
            const isActive = index === activeIndex
            return (
              <button
                key={step.num}
                type="button"
                role="tab"
                aria-selected={isActive}
                onClick={() => selectStep(index)}
                className={cn(
                  "flex min-h-11 shrink-0 items-center gap-2 rounded-md border px-4 text-meta font-semibold whitespace-nowrap transition-colors",
                  isActive
                    ? "border-primary bg-primary text-primary-foreground"
                    : "border-border-strong bg-surface text-text-primary hover:bg-surface-muted"
                )}
              >
                <span className="font-mono">{step.num}</span>
                <span>{step.short}</span>
              </button>
            )
          })}
        </div>

        <Stepper
          steps={STEPS.map((s) => ({ label: s.short }))}
          current={completed ? STEPS.length + 1 : activeIndex + 1}
        />

        {/* ACTIVE STEP DETAIL PANEL */}
        <TwoColumn
          aside={
            <KeyValueList
              layout="stacked"
              items={[
                { label: "Đầu vào", value: current.input },
                { label: "Hệ thống kiểm tra", value: current.systemCheck },
                { label: "Bằng chứng", value: current.evidence, tone: "primary" },
                { label: "Kết quả", value: current.outcome, tone: "ok" },
              ]}
            />
          }
        >
          <div className="space-y-4 rounded-lg border border-border-soft bg-surface-subtle p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-3">
                <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                  <span className="ms text-2xl">{current.icon}</span>
                </span>
                <div>
                  <div className="font-mono text-caption font-semibold text-primary">
                    {`Bước ${current.num} / 06`}
                  </div>
                  <h2 className="text-h2 font-bold text-text-primary">
                    {current.title}
                  </h2>
                </div>
              </div>
              <StatusBadge variant="info">{current.role}</StatusBadge>
            </div>

            <p className="text-body text-text-secondary">{current.body}</p>

            {completed ? (
              <Banner variant="success">
                Bạn đã xem hết 6 bước quy trình hợp đồng ký quỹ trên AgriContract.
              </Banner>
            ) : null}

            <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
              <Button
                type="button"
                variant="outline"
                disabled={activeIndex === 0}
                onClick={() => selectStep(Math.max(0, activeIndex - 1))}
              >
                <span>← Bước trước</span>
              </Button>
              {activeIndex === STEPS.length - 1 ? (
                completed ? (
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => selectStep(0)}
                  >
                    <span>Xem lại từ bước 1</span>
                  </Button>
                ) : (
                  <Button
                    type="button"
                    onClick={() => setCompleted(true)}
                  >
                    <span>Hoàn thành</span>
                  </Button>
                )
              ) : (
                <Button
                  type="button"
                  onClick={() =>
                    selectStep(Math.min(STEPS.length - 1, activeIndex + 1))
                  }
                >
                  <span>Bước tiếp theo →</span>
                </Button>
              )}
            </div>
          </div>
        </TwoColumn>
      </section>

      {/* CLICKABLE 6-CARD OVERVIEW */}
      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Toàn cảnh 6 bước (bấm để xem chi tiết)
        </h2>
        <div className="grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
          {STEPS.map((step, index) => {
            const isActive = index === activeIndex
            return (
              <button
                key={step.num}
                type="button"
                onClick={() => selectStep(index)}
                className={cn(
                  "flex flex-col justify-between gap-4 rounded-lg bg-surface p-6 text-left transition-colors",
                  isActive
                    ? "border-2 border-primary"
                    : "border border-border hover:border-border-strong"
                )}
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
                  <StatusBadge variant={isActive ? "info" : "neutral"}>
                    {step.role}
                  </StatusBadge>
                  <div className="text-h3 font-bold text-text-primary">
                    {step.title}
                  </div>
                  <p className="text-meta text-text-secondary">{step.body}</p>
                </div>
                <div className="rounded-md bg-surface-subtle px-3 py-2 text-caption text-text-secondary">
                  <span className="font-semibold text-text-primary">Bằng chứng: </span>
                  {step.evidence}
                </div>
              </button>
            )
          })}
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
            <div
              key={group.role}
              className="space-y-3 rounded-lg border border-border bg-surface p-5"
            >
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-h3 font-bold text-text-primary">{group.role}</h3>
                <StatusBadge variant={group.tone}>{group.badge}</StatusBadge>
              </div>
              <KeyValueList layout="stacked" items={group.items} />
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
