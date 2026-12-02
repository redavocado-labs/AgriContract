import { useState } from "react"
import { Link } from "react-router-dom"

import { PublicShell, TwoColumn } from "@/shared/layout"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { PublicHeader } from "./layouts/public-header"

type ViewerPerspective = "BUYER" | "SELLER" | "INDEPENDENT"

interface PerspectiveNote {
  yourTurn: boolean
  action: string
  protection: string
}

const PERSPECTIVE_OPTIONS: { key: ViewerPerspective; label: string }[] = [
  { key: "BUYER", label: "Tôi là Bên mua" },
  { key: "SELLER", label: "Tôi là Bên bán / HTX" },
  { key: "INDEPENDENT", label: "Giám định & Trọng tài" },
]

const STEPS: {
  num: string
  short: string
  icon: string
  title: string
  evidence: string
  outcome: string
  byRole: Record<ViewerPerspective, PerspectiveNote>
}[] = [
  {
    num: "01",
    short: "Thoả thuận",
    icon: "forum",
    title: "Thoả thuận điều khoản",
    evidence: "Mã vân tay điều khoản lưu bất biến",
    outcome: "Hai bên chốt cùng một bản điều khoản trước khi ký",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Chọn nguồn hàng, báo giá thử rồi gửi đề nghị kèm khối lượng, lịch chia đợt và ngưỡng chất lượng.",
        protection:
          "Hệ thống tự đối chiếu tồn kho và vùng trồng; mỗi lần chỉnh sửa đều sinh mã vân tay mới để tránh tráo điều khoản.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Xem uy tín bên mua, thương lượng lại lịch giao hoặc đơn giá nếu cần trước khi bước sang ký.",
        protection:
          "Bạn có thể rút đề nghị bất cứ lúc nào trước chữ ký thứ hai mà không bị phạt hay ảnh hưởng uy tín.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Chưa tham gia ở giai đoạn đàm phán giữa hai bên.",
        protection:
          "Toàn bộ điều khoản chất lượng và dung sai được khoá rõ ràng làm căn cứ đối chiếu nếu sau này phát sinh tranh chấp.",
      },
    },
  },
  {
    num: "02",
    short: "Ký & khoá cọc",
    icon: "lock",
    title: "Ký OTP & khoá cọc kích hoạt",
    evidence: "Bản ghi chữ ký OTP & bút toán khoá cọc",
    outcome: "Hợp đồng chỉ bắt đầu chạy sau khi tiền cọc khoá thành công",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Xác nhận đồng ý điều khoản bằng mã OTP và đảm bảo đủ tiền cọc để hệ thống khoá kích hoạt.",
        protection:
          "Tiền cọc nằm ở tài khoản trung gian, không chuyển thẳng cho bên bán; nếu kích hoạt lỗi thì hoàn đủ về đúng chủ.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Ký xác thực OTP trên đúng cùng mã vân tay điều khoản và khoá phần cọc bên bán (nếu hợp đồng có quy định).",
        protection:
          "Bạn chỉ phải chuẩn bị giao hàng sau khi hệ thống xác nhận hợp đồng đã kích hoạt và cọc đã khoá xong.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Không can thiệp việc ký kết hay kích hoạt hợp đồng.",
        protection:
          "Chữ ký OTP, thời điểm ký và mã vân tay điều khoản được lưu bất biến trong chuỗi nhật ký.",
      },
    },
  },
  {
    num: "03",
    short: "Giao từng đợt",
    icon: "local_shipping",
    title: "Khoá tiền đợt, cân & nhận hàng",
    evidence: "Phiếu cân, ảnh thực địa & lịch sử sửa trong 1 giờ",
    outcome: "Mỗi đợt ghi nhận đủ số cân hai phía theo giờ Việt Nam",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Khoá tiền cho đợt trước ngày giao theo lịch; khi hàng tới kho thì ghi nhận khối lượng nhận và xác nhận đạt hoặc báo vấn đề.",
        protection:
          "Tiền chỉ giải ngân khi bạn xác nhận đạt (hoặc hết cửa sổ kiểm hàng mà không báo lỗi).",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Chỉ xuất hàng khi thấy tiền đợt đã khoá; nhập số cân thực tế kèm phiếu cân/ảnh (có 1 giờ sửa nếu gõ nhầm).",
        protection:
          "Nếu bên mua khoá tiền trễ, hạn giao của bạn được tự động lùi tương ứng — không bị tính giao trễ oan.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Chỉ vào cuộc nếu đợt giao phát sinh bất đồng.",
        protection:
          "Mọi tệp phiếu cân và ảnh đều được quét an toàn và gắn dấu thời gian cố định ngay lúc tải lên.",
      },
    },
  },
  {
    num: "04",
    short: "Giám định",
    icon: "verified",
    title: "Giám định độc lập khi có bất đồng",
    evidence: "Biên bản giám định ký số kèm mã băm báo cáo",
    outcome: "Có số liệu đo độc lập thay vì hai bên tranh cãi bằng lời",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Giữ riêng lô hàng tại kho để giám định viên lấy mẫu; trong lúc chờ vẫn có thể chủ động thoả thuận con số với bên bán.",
        protection:
          "Giám định viên được phân công ngẫu nhiên và không thấy tên hay điểm uy tín của hai bên.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Phản hồi báo vấn đề (chấp nhận hoặc yêu cầu giám định độc lập) trong thời hạn quy định.",
        protection:
          "Nếu không đồng ý kết quả lần đầu, bên bị quy lỗi có quyền phản đối 1 lần trong 2 ngày làm việc.",
      },
      INDEPENDENT: {
        yourTurn: true,
        action:
          "Giám định viên tới kho đo mẫu mù và ký nộp biên bản; Trọng tài viên đối chiếu biên bản và duyệt phán quyết.",
        protection:
          "Quy trình mù và cửa sổ phản đối 2 ngày làm việc đảm bảo không cá nhân nào có thể tự ý xử ép một bên.",
      },
    },
  },
  {
    num: "05",
    short: "Giải ngân",
    icon: "payments",
    title: "Tự động giải ngân & hoàn phần dư",
    evidence: "Lệnh chuyển khoản & bút toán sổ cái chỉ ghi thêm",
    outcome: "Số dư đang khoá của đợt về đúng 0 ₫",
    byRole: {
      BUYER: {
        yourTurn: false,
        action:
          "Hệ thống tự động hoàn phần tiền dư (nếu khối lượng thực giao thấp hơn mức khoá) về tài khoản của bạn.",
        protection:
          "Mọi khoản trừ hay hoàn đều tính theo công thức đã ký và có sao kê từng bút toán để đối chiếu.",
      },
      SELLER: {
        yourTurn: false,
        action:
          "Nhận tiền hàng ngay khi đợt hoàn tất mà không phải chờ hết cả hợp đồng dài nhiều tháng.",
        protection:
          "Tiền đã khoá sẵn từ trước nên không lo bên mua trì hoãn hay bùng thanh toán sau khi nhận hàng.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Không tự chuyển tiền thủ công; hệ thống thực thi theo phán quyết cuối.",
        protection:
          "Tiền chỉ dịch chuyển sau khi hết cửa sổ phản đối 2 ngày làm việc hoặc khi phán quyết lần 2 được chốt.",
      },
    },
  },
  {
    num: "06",
    short: "Tất toán & uy tín",
    icon: "gavel",
    title: "Đóng hợp đồng, bất khả kháng & uy tín",
    evidence: "Chuỗi nhật ký bằng chứng kiểm chứng được độc lập",
    outcome: "Hoàn cọc sạch về 0 ₫ và cập nhật uy tín công bằng",
    byRole: {
      BUYER: {
        yourTurn: false,
        action:
          "Nhận lại đủ tiền cọc sau đợt cuối; tải gói bằng chứng vùng trồng và sao kê hợp đồng khi cần kiểm toán.",
        protection:
          "Có quyền đề nghị chấm dứt theo thoả thuận, thay thế hợp đồng hoặc chấm dứt khi bên kia vi phạm đã có phán quyết.",
      },
      SELLER: {
        yourTurn: false,
        action:
          "Nhận lại cọc và ghi nhận lịch sử giao hàng uy tín; nếu gặp thiên tai thì khai bất khả kháng cho riêng đợt bị ảnh hưởng.",
        protection:
          "Cáo buộc một phía không bao giờ làm khoá uy tín; chỉ phán quyết cuối cùng mới ghi vào hồ sơ uy tín.",
      },
      INDEPENDENT: {
        yourTurn: true,
        action:
          "Trọng tài xét hồ sơ bất khả kháng hoặc hồ sơ vi phạm; nếu có phản đối thì một Trọng tài viên khác xét lại độc lập.",
        protection:
          "Hợp đồng chỉ được đóng sau khi đối soát tổng tiền đang khoá về đúng 0 ₫.",
      },
    },
  },
]

export function HowItWorksPage() {
  const [perspective, setPerspective] = useState<ViewerPerspective>("BUYER")
  const [activeIndex, setActiveIndex] = useState(0)
  const [completed, setCompleted] = useState(false)

  const current = STEPS[activeIndex] ?? STEPS[0]!
  const note = current.byRole[perspective]

  function selectStep(index: number) {
    setActiveIndex(index)
    setCompleted(false)
  }

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Cách hoạt động — AgriContract</title>

      <div className="space-y-12">
        {/* HERO 2 COLUMNS */}
        <section className="animate-fade-up grid grid-cols-1 items-center gap-8 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:p-8">
          <div className="space-y-4">
            <StatusBadge variant="info">Quy trình 6 bước theo vai trò</StatusBadge>
            <h1 className="text-display font-bold text-text-primary">
              Từ lúc bắt tay đến khi tiền về tài khoản
            </h1>
            <p className="text-body text-text-secondary">
              Chọn đúng vai trò của bạn bên dưới để xem bước nào đến lượt mình thao tác và hệ thống bảo vệ bạn ở điểm nào.
            </p>
          </div>
          <figure className="group overflow-hidden rounded-lg border border-border-soft bg-surface-subtle">
            <img
              src="/images/coffee-harvest.jpg"
              alt="Nông dân thu hoạch quả cà phê chín đỏ chuẩn bị giao theo từng đợt hợp đồng"
              className="aspect-video w-full object-cover transition-transform duration-500 group-hover:scale-105"
            />
          </figure>
        </section>

        {/* INTERACTIVE ROLE-AWARE FLOW */}
        <section className="animate-fade-up-1 space-y-6 rounded-lg border border-border bg-surface p-6 lg:p-8">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-border-soft pb-5">
            <div className="space-y-1">
              <h2 className="text-h2 font-bold text-text-primary">
                Xem quy trình theo góc nhìn của bạn
              </h2>
              <p className="text-meta text-text-secondary">
                Các bước có chấm xanh là lúc đến lượt vai trò bạn chọn hành động.
              </p>
            </div>
            <SegmentedControl
              options={PERSPECTIVE_OPTIONS}
              value={perspective}
              onChange={(val) => setPerspective(val as ViewerPerspective)}
              aria-label="Chọn vai trò xem quy trình"
            />
          </div>

          <div
            role="tablist"
            aria-label="Chọn bước trong vòng đời hợp đồng"
            className="no-scrollbar flex gap-2 overflow-x-auto pb-1"
          >
            {STEPS.map((step, index) => {
              const isActive = index === activeIndex
              const isYourTurn = step.byRole[perspective].yourTurn
              return (
                <button
                  key={step.num}
                  type="button"
                  role="tab"
                  aria-selected={isActive}
                  onClick={() => selectStep(index)}
                  className={cn(
                    "flex min-h-11 shrink-0 cursor-pointer items-center gap-2 rounded-md border px-4 text-meta font-semibold whitespace-nowrap transition-all duration-200",
                    isActive
                      ? "border-primary bg-primary text-primary-foreground"
                      : "border-border-strong bg-surface text-text-primary hover:bg-surface-muted"
                  )}
                >
                  <span className="font-mono">{step.num}</span>
                  <span>{step.short}</span>
                  {isYourTurn ? (
                    <span
                      aria-hidden="true"
                      className={cn(
                        "size-2 rounded-full",
                        isActive ? "bg-primary-foreground" : "bg-info"
                      )}
                    />
                  ) : null}
                </button>
              )
            })}
          </div>

          <Stepper
            steps={STEPS.map((s) => ({ label: s.short }))}
            current={completed ? STEPS.length + 1 : activeIndex + 1}
          />

          <div key={`${perspective}-${current.num}`} className="animate-fade-up">
            <TwoColumn
              aside={
                <KeyValueList
                  layout="stacked"
                  items={[
                    {
                      label: "Bạn được bảo vệ thế nào",
                      value: note.protection,
                      tone: "primary",
                    },
                    { label: "Bằng chứng lưu lại", value: current.evidence },
                    { label: "Kết quả bước này", value: current.outcome, tone: "ok" },
                  ]}
                />
              }
            >
              <div className="flex h-full flex-col justify-between gap-5 rounded-lg border border-border-soft bg-surface-subtle p-5">
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-3">
                      <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                        <span className="ms text-2xl">{current.icon}</span>
                      </span>
                      <div>
                        <div className="font-mono text-caption font-semibold text-primary">
                          {`Bước ${current.num} / 06`}
                        </div>
                        <h3 className="text-h2 font-bold text-text-primary">
                          {current.title}
                        </h3>
                      </div>
                    </div>
                    <StatusBadge variant={note.yourTurn ? "info" : "neutral"}>
                      {note.yourTurn
                        ? "Đến lượt bạn thao tác"
                        : "Hệ thống / Bên kia xử lý"}
                    </StatusBadge>
                  </div>

                  <p className="text-body text-text-secondary">{note.action}</p>

                  {completed ? (
                    <Banner variant="success">
                      Bạn đã xem hết 6 bước theo vai trò đã chọn. Bạn có thể đổi sang vai trò khác ở trên để xem phía đối tác.
                    </Banner>
                  ) : null}
                </div>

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
          </div>
        </section>

        <Banner variant="info">
          Nguyên tắc bất biến: Cáo buộc từ một phía không bao giờ tự động trừ tiền hay khoá uy tín.
          Mọi hậu quả tài chính chỉ chạy sau phán quyết cuối cùng.
        </Banner>

        {/* CTA */}
        <section className="flex flex-col items-start justify-between gap-4 rounded-lg border border-border bg-surface p-6 sm:flex-row sm:items-center">
          <div className="space-y-1">
            <h2 className="text-h2 font-bold text-text-primary">
              Thử tính dòng tiền ký quỹ cho hợp đồng của bạn?
            </h2>
            <p className="text-meta text-text-secondary">
              Dùng bảng mô phỏng ký quỹ trực tiếp hoặc vào sàn xem nguồn hàng đang mở bán.
            </p>
          </div>
          <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
            <Link to="/escrow" className={buttonVariants({ size: "lg" })}>
              <span>Mô phỏng ký quỹ</span>
            </Link>
            <Link
              to="/listings"
              className={buttonVariants({ variant: "outline", size: "lg" })}
            >
              <span>Xem sàn nguồn hàng</span>
            </Link>
          </div>
        </section>
      </div>
    </PublicShell>
  )
}
