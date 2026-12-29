import { useState } from "react"

import { AppTopBar, SiteHeader } from "@/shared/layout"
import { ActionRow } from "@/shared/ui/action-row"
import { Banner } from "@/shared/ui/banner"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { FactGrid } from "@/shared/ui/fact-grid"
import { NextStep } from "@/shared/ui/next-step"
import { OTPInput } from "@/shared/ui/otp-input"
import { PageHeader } from "@/shared/ui/page-header"
import { RecordCard } from "@/shared/ui/record-card"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"

export function MobileComponentShowcase() {
  const [sheetOpen, setSheetOpen] = useState(false)
  const [otp, setOtp] = useState("427")

  return (
    <div className="mx-auto max-w-(--container-public) space-y-8 px-6 py-10">
      <title>Mobile Components (390 px) — AgriContract</title>

      <header className="space-y-2 border-b border-border pb-6">
        <div className="text-caption text-text-muted">AgriContract — Design System</div>
        <h1 className="text-h1 font-bold text-text-primary">
          Component cho mobile (390 px)
        </h1>
        <a href="/components" className="inline-block text-meta font-semibold text-primary underline">
          ← Về component library desktop
        </a>
      </header>

      <div className="flex flex-wrap items-start gap-8">
        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">1 · AppTopBar</div>
          <div className="overflow-hidden rounded-lg border border-border-strong bg-page-bg">
            <AppTopBar title="Tổng quan" hasUnreadNotifications onMenuClick={() => {}} onNotificationClick={() => {}} />
            <div className="p-4 text-caption text-text-secondary">Nội dung màn hình…</div>
          </div>
        </div>

        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">2 · SiteHeader (container query)</div>
          <div className="overflow-hidden rounded-lg border border-border-strong bg-page-bg">
            <SiteHeader
              unreadCount={2}
              menuSection={{
                title: "Công ty Nam Sơn",
                items: [
                  { key: "notifications", label: "Thông báo", icon: "notifications", badge: 2, to: "/notifications" },
                  { key: "logout", label: "Đăng xuất", icon: "logout", danger: true },
                ],
              }}
            />
            <div className="p-4 text-caption text-text-secondary">Bấm Menu để mở điều hướng di động.</div>
          </div>
        </div>

        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">3 · PageHeader &amp; NextStep</div>
          <div className="space-y-4 overflow-hidden rounded-lg border border-border-strong bg-page-bg p-4">
            <PageHeader
              crumbs={[{ label: "Hợp đồng", to: "/contracts" }, { label: "Cột mốc 2" }]}
              badges={[<StatusBadge key="1" variant="info">Đến lượt bạn</StatusBadge>]}
              title="Cột mốc 2"
              action={<Button size="lg">Ghi nhận cân</Button>}
            />
            <NextStep
              tone="action"
              heading="Đến lượt bạn cân hàng"
              detail="Hạn: 17:00 thứ Tư 02/12 (giờ VN)"
              cta="Ghi nhận cân"
              onAction={() => {}}
            />
          </div>
        </div>

        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">4 · ActionRow &amp; RecordCard</div>
          <div className="space-y-3 overflow-hidden rounded-lg border border-border-strong bg-page-bg p-4">
            <ActionRow
              lead={<span className="ms">scale</span>}
              title="Đợt 2 · HĐ-2026-0142"
              badge="Đến lượt bạn"
              tone="info"
              cta="Ghi nhận cân"
              ctaVariant="default"
              onAction={() => {}}
              highlight
            />
            <FactGrid
              items={[
                { label: "Tổng giá trị", value: "1.426.800.000,00 ₫", wide: "phone" },
                { label: "Khối lượng", value: "12.000 kg" },
                { label: "Độ ẩm", value: "≤ 12,5 %" },
              ]}
            />
            <RecordCard
              code="HĐ-2026-0142"
              badge={<StatusBadge variant="locked">Tiền đã khoá</StatusBadge>}
              rows={[{ label: "Đối tác", value: "HTX Ea Kar" }]}
            />
          </div>
        </div>

        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">5 · Stepper (vertical) &amp; Banner</div>
          <div className="space-y-4 overflow-hidden rounded-lg border border-border-strong bg-page-bg p-4">
            <Stepper
              orientation="vertical"
              currentBadgeLabel="Đang nhập"
              current={2}
              steps={["Khoá tiền", "Cân hàng", "Nhận hàng", "Tất toán"]}
            />
            <Banner variant="locked">Tiền đợt giao đã được khoá trong tài khoản bảo chứng.</Banner>
          </div>
        </div>

        <div className="w-96 space-y-2">
          <div className="text-body-sm font-semibold text-text-primary">6 · BottomSheet</div>
          <div className="flex min-h-40 items-center justify-center overflow-hidden rounded-lg border border-border-strong bg-page-bg p-4">
            <Button size="lg" onClick={() => setSheetOpen(true)}>
              Mở bottom sheet
            </Button>
          </div>
          <BottomSheet
            open={sheetOpen}
            onOpenChange={setSheetOpen}
            title="Xác nhận ký hợp đồng"
            description="Nhập mã OTP gửi tới số điện thoại đăng ký."
          >
            <OTPInput value={otp} onChange={setOtp} className="mb-5" />
            <Button size="lg" fullWidth className="mb-2">
              Xác nhận
            </Button>
            <Button variant="ghost" fullWidth onClick={() => setSheetOpen(false)}>
              Huỷ
            </Button>
          </BottomSheet>
        </div>
      </div>
    </div>
  )
}
