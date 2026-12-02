import { useState } from "react"
import { Link } from "react-router-dom"

import { PublicShell } from "@/shared/layout"
import { formatQuantityKg } from "@/shared/lib/decimal-display"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

type ScenarioKey = "clean" | "shortfall" | "dispute" | "force_majeure"

const PRESET_VOLUMES = [
  { key: "5000", label: "5.000 kg" },
  { key: "12000", label: "12.000 kg" },
  { key: "25000", label: "25.000 kg" },
]

const PRESET_MILESTONES = [
  { key: "1", label: "1 đợt" },
  { key: "2", label: "2 đợt" },
  { key: "3", label: "3 đợt" },
  { key: "4", label: "4 đợt" },
]

const SCENARIOS: {
  key: ScenarioKey
  label: string
  badge: string
  tone: "success" | "warning" | "info" | "danger"
  summary: string
  sellerRatio: number
  reputationNote: string
}[] = [
  {
    key: "clean",
    label: "Hàng đạt chuẩn",
    badge: "Tất toán sạch",
    tone: "success",
    summary:
      "Bên mua xác nhận hàng đạt. Hệ thống giải ngân 100 % giá trị đợt cho bên bán ngay sau khi xác nhận.",
    sellerRatio: 1,
    reputationNote: "Cả hai bên tăng điểm hoàn thành hợp đồng.",
  },
  {
    key: "shortfall",
    label: "Giao thiếu 10 %",
    badge: "Thanh toán theo thực giao",
    tone: "warning",
    summary:
      "Bên bán chỉ giao 90 % khối lượng cam kết. Hệ thống trả theo khối lượng thực giao và hoàn 10 % còn lại cho bên mua.",
    sellerRatio: 0.9,
    reputationNote:
      "Nếu thiếu vượt ngưỡng phạt mà không có lý do bất khả kháng, Trọng tài xem xét chế tài.",
  },
  {
    key: "dispute",
    label: "Giảm giá 15 % sau giám định",
    badge: "Theo biên bản độc lập",
    tone: "warning",
    summary:
      "Giám định viên độc lập xác nhận độ ẩm vượt ngưỡng trong biên cho phép trừ tiền 15 %. Tiền chạy sau cửa sổ phản đối 2 ngày làm việc.",
    sellerRatio: 0.85,
    reputationNote: "Phán quyết ghi bất biến; bên thua chịu phí giám định.",
  },
  {
    key: "force_majeure",
    label: "Bất khả kháng (thiên tai)",
    badge: "Miễn trách nhiệm",
    tone: "info",
    summary:
      "Trọng tài chấp thuận sự kiện bất khả kháng làm mất trắng đợt giao. Toàn bộ tiền đợt hoàn về cho bên mua.",
    sellerRatio: 0,
    reputationNote: "Không phạt tiền, không trừ điểm uy tín của hai bên.",
  },
]

const GUARANTEES = [
  {
    icon: "gavel",
    title: "Cáo buộc không bao giờ trừ tiền",
    body: "Chỉ phán quyết cuối cùng sau cửa sổ phản đối 2 ngày làm việc mới kích hoạt lệnh chi trả chế tài hoặc ảnh hưởng uy tín.",
  },
  {
    icon: "receipt_long",
    title: "Đối soát 0 ₫ trước khi đóng",
    body: "Hợp đồng chỉ khép lại khi tổng tiền đang khoá trên sổ cái về đúng 0 ₫ — không để sót hay treo tiền của bất kỳ bên nào.",
  },
  {
    icon: "verified_user",
    title: "Sổ cái chỉ ghi thêm",
    body: "Mọi bút toán khoá, giải ngân và hoàn tiền đều không thể sửa hay xoá; số dư luôn được tính lại trực tiếp từ sổ cái.",
  },
]

const UNIT_PRICE_VND = 118_900
const DEPOSIT_RATE = 0.1

export function EscrowPage() {
  const [volumeKey, setVolumeKey] = useState("12000")
  const [milestoneKey, setMilestoneKey] = useState("3")
  const [scenarioKey, setScenarioKey] = useState<ScenarioKey>("clean")

  const volumeKg = Number(volumeKey)
  const milestoneCount = Number(milestoneKey)
  const scenario =
    SCENARIOS.find((item) => item.key === scenarioKey) ?? SCENARIOS[0]!

  const totalValue = volumeKg * UNIT_PRICE_VND
  const depositAmount = Math.round(totalValue * DEPOSIT_RATE)
  const milestoneKg = Math.round(volumeKg / milestoneCount)
  const milestoneLocked = Math.round(totalValue / milestoneCount)
  const sellerPayout = Math.round(milestoneLocked * scenario.sellerRatio)
  const buyerRefund = milestoneLocked - sellerPayout
  const sellerPercent = Math.round(scenario.sellerRatio * 100)
  const buyerPercent = 100 - sellerPercent

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Về ký quỹ — AgriContract</title>

      <div className="space-y-12">
        {/* HERO 2 COLUMNS */}
        <section className="animate-fade-up grid grid-cols-1 items-center gap-8 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:p-8">
          <div className="space-y-4">
            <StatusBadge variant="locked">Ký quỹ bảo chứng</StatusBadge>
            <h1 className="text-display font-bold text-text-primary">
              Tiền khoá trước khi giao, giải ngân đúng từng đồng
            </h1>
            <p className="text-body text-text-secondary">
              Thử chọn quy mô hợp đồng và tình huống bên dưới để thấy chính xác số tiền khoá, số giải ngân và số hoàn trả trên mỗi đợt giao.
            </p>
          </div>
          <figure className="group overflow-hidden rounded-lg border border-border-soft bg-surface-subtle">
            <img
              src="/images/coffee-parchment.jpg"
              alt="Hạt cà phê nhân thóc phơi đều chuẩn bị giao theo hợp đồng ký quỹ"
              className="aspect-video w-full object-cover transition-transform duration-500 group-hover:scale-105"
            />
          </figure>
        </section>

        {/* INTERACTIVE ESCROW SIMULATOR */}
        <section className="animate-fade-up-1 space-y-6 rounded-lg border border-border bg-surface p-6 lg:p-8">
          <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-soft pb-5">
            <div className="space-y-1">
              <StatusBadge variant="locked">Mô phỏng dòng tiền trực tiếp</StatusBadge>
              <h2 className="text-h2 font-bold text-text-primary">
                Thử tính tiền khoá &amp; giải ngân cho 1 đợt giao
              </h2>
              <p className="text-meta text-text-secondary">
                Đơn giá tham chiếu 118.900 ₫/kg · Cọc kích hoạt 10 % · Khoá tiền đợt trước ngày giao.
              </p>
            </div>
            <div className="flex flex-wrap gap-4">
              <div className="space-y-1.5">
                <div className="text-caption font-semibold text-text-secondary">
                  Khối lượng hợp đồng
                </div>
                <SegmentedControl
                  options={PRESET_VOLUMES}
                  value={volumeKey}
                  onChange={setVolumeKey}
                  aria-label="Chọn khối lượng hợp đồng mẫu"
                />
              </div>
              <div className="space-y-1.5">
                <div className="text-caption font-semibold text-text-secondary">
                  Số đợt giao
                </div>
                <SegmentedControl
                  options={PRESET_MILESTONES}
                  value={milestoneKey}
                  onChange={setMilestoneKey}
                  aria-label="Chọn số đợt giao mẫu"
                />
              </div>
            </div>
          </div>

          {/* SCENARIO TABS */}
          <div className="space-y-2">
            <div className="text-caption font-semibold text-text-secondary">
              Chọn tình huống phát sinh ở đợt giao ({formatQuantityKg(milestoneKg)})
            </div>
            <div
              role="tablist"
              aria-label="Chọn tình huống xử lý tiền"
              className="no-scrollbar flex gap-2 overflow-x-auto pb-1"
            >
              {SCENARIOS.map((item) => {
                const active = item.key === scenarioKey
                return (
                  <button
                    key={item.key}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    onClick={() => setScenarioKey(item.key)}
                    className={cn(
                      "min-h-11 shrink-0 cursor-pointer rounded-md border px-4 text-meta font-semibold whitespace-nowrap transition-all duration-200",
                      active
                        ? "border-primary bg-primary text-primary-foreground"
                        : "border-border-strong bg-surface text-text-primary hover:bg-surface-muted"
                    )}
                  >
                    {item.label}
                  </button>
                )
              })}
            </div>
          </div>

          {/* LIVE RESULT */}
          <div
            key={`${volumeKey}-${milestoneKey}-${scenarioKey}`}
            className="animate-fade-up grid grid-cols-1 gap-6 lg:grid-cols-2"
          >
            {/* Left: Visual split & explanation */}
            <div className="flex flex-col justify-between gap-5 rounded-lg border border-border-soft bg-surface-subtle p-5">
              <div className="space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h3 className="text-h3 font-bold text-text-primary">
                    {scenario.label}
                  </h3>
                  <StatusBadge variant={scenario.tone}>{scenario.badge}</StatusBadge>
                </div>
                <p className="text-meta text-text-secondary">{scenario.summary}</p>
              </div>

              {/* Allocation bar */}
              <div className="space-y-3">
                <div className="flex items-center justify-between text-caption font-semibold">
                  <span className="text-success-strong">
                    Giải ngân bên bán: {sellerPercent} %
                  </span>
                  <span className="text-info-strong">
                    Hoàn bên mua: {buyerPercent} %
                  </span>
                </div>
                <div className="flex h-3 w-full overflow-hidden rounded-full bg-surface-muted">
                  {sellerPercent > 0 ? (
                    <div
                      className="h-full bg-success transition-all duration-300"
                      style={{ width: `${sellerPercent}%` }}
                    />
                  ) : null}
                  {buyerPercent > 0 ? (
                    <div
                      className="h-full bg-info transition-all duration-300"
                      style={{ width: `${buyerPercent}%` }}
                    />
                  ) : null}
                </div>
                <p className="text-caption text-text-secondary">
                  {scenario.reputationNote}
                </p>
              </div>
            </div>

            {/* Right: Exact numbers */}
            <div className="rounded-lg border border-border-soft bg-surface p-5">
              <KeyValueList
                items={[
                  {
                    label: "Tổng giá trị hợp đồng",
                    value: <MoneyDisplay amount={totalValue} sign="neutral" />,
                  },
                  {
                    label: "Cọc kích hoạt (10 %)",
                    value: <MoneyDisplay amount={depositAmount} sign="neutral" />,
                    tone: "locked",
                  },
                  {
                    label: "Tiền đã khoá cho đợt này",
                    value: <MoneyDisplay amount={milestoneLocked} sign="neutral" />,
                    tone: "locked",
                  },
                  {
                    label: "Giải ngân cho bên bán",
                    value: <MoneyDisplay amount={sellerPayout} sign="neutral" />,
                    tone: "ok",
                  },
                  {
                    label: "Hoàn lại cho bên mua",
                    value: <MoneyDisplay amount={buyerRefund} sign="neutral" />,
                    tone: buyerRefund > 0 ? "primary" : undefined,
                  },
                  {
                    label: "Số dư khoá sau tất toán đợt",
                    value: "0 ₫ (đã đối soát)",
                    tone: "ok",
                  },
                ]}
              />
            </div>
          </div>
        </section>

        <Banner variant="locked">
          Ký hợp đồng chưa đồng nghĩa kích hoạt. Hợp đồng chỉ bắt đầu khi hệ thống xác nhận tiền cọc đã khoá thành công trên ngân hàng.
        </Banner>

        {/* 3 GUARANTEES */}
        <section className="animate-fade-up-2 space-y-4">
          <h2 className="text-h2 font-bold text-text-primary">
            Ba nguyên tắc bảo vệ tiền của cả hai bên
          </h2>
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
            {GUARANTEES.map((item) => (
              <article
                key={item.title}
                className="space-y-2 rounded-lg border border-border bg-surface p-5 transition-all duration-200 hover:-translate-y-0.5 hover:border-border-strong"
              >
                <span className="ms text-2xl text-primary">{item.icon}</span>
                <h3 className="text-h3 font-bold text-text-primary">
                  {item.title}
                </h3>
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
              Xem nguồn hàng đang mở bán hoặc xem quy trình 6 bước theo vai trò của bạn.
            </p>
          </div>
          <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
            <Link to="/listings" className={buttonVariants({ size: "lg" })}>
              <span>Xem sàn nguồn hàng</span>
            </Link>
            <Link
              to="/how-it-works"
              className={buttonVariants({ variant: "outline", size: "lg" })}
            >
              <span>Xem quy trình 6 bước</span>
            </Link>
          </div>
        </section>
      </div>
    </PublicShell>
  )
}
