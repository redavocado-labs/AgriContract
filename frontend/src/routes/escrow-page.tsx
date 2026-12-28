import { useState } from "react"
import { Link } from "react-router-dom"

import {
  ESCROW_DEPOSIT_RATE,
  ESCROW_GUARANTEES,
  ESCROW_PRESET_MILESTONES,
  ESCROW_PRESET_VOLUMES,
  ESCROW_SCENARIOS,
  ESCROW_UNIT_PRICE_VND,
  type EscrowScenarioKey,
} from "@/shared/content/escrow-scenarios"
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

export function EscrowPage() {
  const [volumeKey, setVolumeKey] = useState("12000")
  const [milestoneKey, setMilestoneKey] = useState("3")
  const [scenarioKey, setScenarioKey] = useState<EscrowScenarioKey>("clean")

  const volumeKg = Number(volumeKey)
  const milestoneCount = Number(milestoneKey)
  const scenario =
    ESCROW_SCENARIOS.find((item) => item.key === scenarioKey) ??
    ESCROW_SCENARIOS[0]!

  const totalValue = volumeKg * ESCROW_UNIT_PRICE_VND
  const depositAmount = Math.round(totalValue * ESCROW_DEPOSIT_RATE)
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
                  options={ESCROW_PRESET_VOLUMES}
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
                  options={ESCROW_PRESET_MILESTONES}
                  value={milestoneKey}
                  onChange={setMilestoneKey}
                  aria-label="Chọn số đợt giao mẫu"
                />
              </div>
            </div>
          </div>

          <div className="space-y-2">
            <div className="text-caption font-semibold text-text-secondary">
              Chọn tình huống phát sinh ở đợt giao ({formatQuantityKg(milestoneKg)})
            </div>
            <div
              role="tablist"
              aria-label="Chọn tình huống xử lý tiền"
              className="no-scrollbar flex gap-2 overflow-x-auto pb-1"
            >
              {ESCROW_SCENARIOS.map((item) => {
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

          <div
            key={`${volumeKey}-${milestoneKey}-${scenarioKey}`}
            className="animate-fade-up grid grid-cols-1 gap-6 lg:grid-cols-2"
          >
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

              <div className="space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 text-caption font-semibold whitespace-nowrap">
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

            <div>
              <KeyValueList
                className="py-3"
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

        <section className="animate-fade-up-2 space-y-4">
          <h2 className="text-h2 font-bold text-text-primary">
            Ba nguyên tắc bảo vệ tiền của cả hai bên
          </h2>
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
            {ESCROW_GUARANTEES.map((item) => (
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
