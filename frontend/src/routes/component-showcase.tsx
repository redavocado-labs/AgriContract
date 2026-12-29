import { FactGrid } from "@/shared/ui/fact-grid"
import { useState } from "react"

import {
  FilterPanel,
  ListingCard,
  PriceStrip,
  QuotePanel,
} from "@/features/listings"
import { PlotRow } from "@/features/plots"
import {
  AppShell,
  AppTopBar,
  PublicShell,
  SiteHeader,
  TwoColumn,
} from "@/shared/layout"
import { ActionRow } from "@/shared/ui/action-row"
import { Avatar } from "@/shared/ui/avatar"
import { Banner } from "@/shared/ui/banner"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { BrandLogo } from "@/shared/ui/brand-logo"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { DangerConfirmDialog } from "@/shared/ui/danger-confirm-dialog"
import { DataTable } from "@/shared/ui/data-table"
import { Deadline } from "@/shared/ui/deadline"
import { Drawer } from "@/shared/ui/drawer"
import { DropdownMenu } from "@/shared/ui/dropdown-menu"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { NextStep } from "@/shared/ui/next-step"
import { OTPInput } from "@/shared/ui/otp-input"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonCard, SkeletonRow, SkeletonText } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"

const SIDEBAR_ITEMS = [
  { label: "Việc cần làm", icon: "dashboard", href: "/workspace", active: true },
  { label: "Hợp đồng của tôi", icon: "description", href: "/contracts" },
  { label: "Sàn nguồn hàng", icon: "storefront", href: "/listings" },
  { label: "Lô đất của tôi", icon: "map", href: "/seller/plots" },
]

export function ComponentShowcase() {
  const [tab, setTab] = useState("overview")
  const [segment, setSegment] = useState("2")
  const [modalOpen, setModalOpen] = useState(false)
  const [dangerOpen, setDangerOpen] = useState(false)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [sheetOpen, setSheetOpen] = useState(false)
  const [filterSearch, setFilterSearch] = useState("")
  const [filterChips, setFilterChips] = useState<FilterChip[]>([
    { key: "province", label: "Tỉnh: Đắk Lắk", removable: true },
    { key: "eudr", label: "Đạt sàng lọc rừng", removable: true },
  ])
  const [otp, setOtp] = useState("482")
  const [page, setPage] = useState(1)

  return (
    <div className="mx-auto max-w-(--container-public) space-y-10 px-6 py-10">
      <title>Component Library — AgriContract</title>

      <header className="space-y-2 border-b border-border pb-6">
        <BrandLogo />
        <h1 className="text-display font-bold text-text-primary">
          AgriContract — Component Library
        </h1>
        <p className="text-body text-text-secondary">
          Bộ thành phần chuẩn hoá (G1–G5). Xem bản 390 px tại{" "}
          <a href="/components/mobile" className="font-semibold text-primary underline">
            /components/mobile
          </a>
          .
        </p>
      </header>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Button (≥ 44 px, fullWidth)
        </h2>
        <div className="flex flex-wrap items-center gap-3">
          <Button>Ký hợp đồng</Button>
          <Button variant="outline">Xem chi tiết</Button>
          <Button variant="ghost">Tính lại</Button>
          <Button variant="destructive">Huỷ hợp đồng</Button>
          <Button variant="link">Điều khoản</Button>
          <Button disabled>Ít nhất 5.000 kg</Button>
          <Button size="lg">Gửi đề nghị · 48 px</Button>
          <Button size="icon" variant="outline" aria-label="Tải xuống">
            <span className="ms text-xl">download</span>
          </Button>
        </div>
        <div className="max-w-sm">
          <Button size="lg" fullWidth>
            Nút toàn chiều rộng (fullWidth)
          </Button>
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          StatusBadge &amp; Banner (gồm biến thể locked)
        </h2>
        <div className="flex flex-wrap gap-2">
          <StatusBadge variant="neutral">Chưa bắt đầu</StatusBadge>
          <StatusBadge variant="info">Đến lượt bạn cân hàng</StatusBadge>
          <StatusBadge variant="locked">Tiền đã khoá</StatusBadge>
          <StatusBadge variant="warning">Đang tranh chấp</StatusBadge>
          <StatusBadge variant="danger">Khoá tiền thất bại</StatusBadge>
          <StatusBadge variant="success">Đang thực hiện</StatusBadge>
        </div>
        <div className="space-y-3">
          <Banner variant="info">Hợp đồng HĐ-2026-0142 đã được ký bởi cả hai bên.</Banner>
          <Banner variant="locked">
            Đã khoá ký quỹ <MoneyDisplay amount={5_000_000_000} sign="neutral" /> trong tài khoản bảo chứng.
          </Banner>
          <Banner variant="warning">Cột mốc đang chờ rà soát bổ sung trước khi tất toán.</Banner>
          <Banner variant="danger" actionLabel="Thử khoá lại">
            Hợp đồng đã ký nhưng chưa khoá được ký quỹ.
          </Banner>
          <Banner variant="success">Đợt giao đã tất toán đầy đủ theo biên bản nghiệm thu.</Banner>
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          PageHeader, NextStep &amp; ActionRow
        </h2>
        <div className="space-y-4 rounded-lg border border-border bg-page-bg p-5">
          <PageHeader
            crumbs={[
              { label: "Hợp đồng", to: "/contracts" },
              { label: "HĐ-2026-0142", mono: true },
            ]}
            badges={[
              <StatusBadge key="1" variant="success">Đang thực hiện</StatusBadge>,
              <StatusBadge key="2" variant="locked">Tiền đã khoá</StatusBadge>,
            ]}
            title="Hợp đồng cà phê Robusta Buôn Hồ"
            subtitle="Đối tác: HTX Cà phê Buôn Hồ · 12.000 kg · 3 đợt giao"
            action={<Button size="lg">Ghi nhận cân hàng</Button>}
            menu={
              <DropdownMenu
                triggerLabel="Thao tác khác"
                items={[
                  { key: "replace", label: "Đề nghị thay thế hợp đồng" },
                  { key: "terminate", label: "Đề nghị chấm dứt", danger: true },
                ]}
              />
            }
          />
          <NextStep
            tone="action"
            heading="Đến lượt bạn cân hàng đợt 2"
            detail="Hạn giao: 17:00 thứ Tư 02/12 (giờ VN)"
            cta="Ghi nhận cân"
            to="/contracts"
          />
          <div className="overflow-hidden rounded-lg border border-border divide-y divide-border-soft">
            <ActionRow
              lead={<span className="ms">scale</span>}
              title="Đợt 2 · HĐ-2026-0142"
              badge="Đến lượt bạn cân hàng"
              tone="info"
              meta="12.000 kg · Robusta Buôn Hồ"
              due="còn 22 giờ"
              dueTone="warn"
              cta="Ghi nhận cân"
              ctaVariant="default"
              to="/contracts"
              highlight
            />
            <ActionRow
              lead={<span className="ms">description</span>}
              title="HĐ-2026-0118 · HTX Ea Kar"
              badge="Tiền đã khoá"
              tone="locked"
              meta="8.500 kg · 1.010.650.000 ₫"
              cta="Xem hợp đồng"
              to="/contracts"
            />
          </div>
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          StatTile, FactGrid, KeyValueList, Stepper &amp; Deadline
        </h2>
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
          <StatTile label="Hợp đồng đang hoạt động" value="14" note="3 đợt giao trong tuần" />
          <StatTile
            label="Tổng ký quỹ đang khoá"
            value={<MoneyDisplay amount={32_400_000_000} sign="neutral" emphasis="large" />}
            tone="locked"
          />
          <StatTile label="Việc cần xử lý" value="3" tone="warn" />
          <StatTile label="Điểm uy tín" value="92/100" tone="primary" />
        </div>
        <FactGrid
          items={[
            { label: "Khối lượng", value: "12.000 kg", icon: "scale" },
            { label: "Độ ẩm", value: "≤ 12,5 %" },
            { label: "Đơn giá", value: "118.900,00 ₫/kg", tone: "primary" },
            { label: "Giao từ", value: "15/01/2027", note: "3 đợt" },
          ]}
        />
        <KeyValueList
          items={[
            { label: "Tiêu chuẩn chất lượng", value: "TCVN 4193:2014" },
            { label: "Tổng giá trị", value: <MoneyDisplay amount={1_426_800_000} sign="neutral" />, tone: "primary" },
            { label: "Hash hợp đồng", value: <ContentHashDisplay hash="a3f9e1d4c21b7f80a3f9e1d4c21b7f80a3f9e1d4c21b7f80a3f9e1d4c21b7f80" />, wrapValue: true },
          ]}
        />
        <div className="rounded-lg border border-border bg-surface p-5">
          <Stepper
            steps={[
              { label: "Khoá tiền", when: "01/12/2026" },
              { label: "Cân hàng", when: "02/12/2026" },
              { label: "Nhận hàng" },
              { label: "Xác nhận đạt" },
              { label: "Trả tiền" },
            ]}
            current={2}
          />
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <Deadline dueAt={new Date(Date.now() + 2 * 86_400_000)} label="Hạn giao" />
          <Deadline dueAt={new Date(Date.now() - 86_400_000)} />
          <Deadline seconds={292} format="inline" label="Mã OTP" />
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          AppShell, PublicShell, AppTopBar &amp; SiteHeader
        </h2>
        <div className="overflow-hidden rounded-lg border border-border">
          <AppTopBar title="Hợp đồng" reputationScore={92} hasUnreadNotifications onMenuClick={() => {}} onNotificationClick={() => {}} />
        </div>
        <div className="overflow-hidden rounded-lg border border-border">
          <SiteHeader />
        </div>
        <div className="overflow-hidden rounded-lg border border-border">
          <AppShell
            items={SIDEBAR_ITEMS}
            organizationName="HTX Cà phê Buôn Hồ"
            title="Hợp đồng HĐ-2026-0142"
            crumbs={[{ label: "Hợp đồng", to: "/contracts" }, { label: "HĐ-2026-0142", mono: true }]}
            aside={<StatusBadge variant="locked">Tiền đã khoá</StatusBadge>}
            className="min-h-0"
          >
            <TwoColumn
              aside={
                <div className="rounded-lg border border-border bg-surface p-5 text-meta text-text-secondary">
                  Cột phụ cố định 340 px.
                </div>
              }
            >
              <div className="rounded-lg border border-border bg-surface p-5 text-meta text-text-secondary">
                Cột chính trong container 1160 px.
              </div>
            </TwoColumn>
          </AppShell>
        </div>
        <div className="overflow-hidden rounded-lg border border-border">
          <PublicShell header={<SiteHeader />} className="min-h-0">
            <div className="rounded-lg border border-border bg-surface p-5 text-meta text-text-secondary">
              Nội dung công khai trong container 1280 px.
            </div>
          </PublicShell>
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Domain blocks — Listings &amp; Plots
        </h2>
        <PriceStrip
          items={[
            { id: "r1", label: "Robusta Đắk Lắk", priceVnd: 118_900, unit: "/ kg", deltaPercent: 1.4 },
            { id: "r2", label: "Robusta Gia Lai", priceVnd: 118_200, unit: "/ kg", deltaPercent: -0.5 },
          ]}
        />
        <ListingCard
          id="demo-1"
          title="Cà phê Robusta nhân xô sàng 18 · Buôn Hồ"
          sellerName="HTX Cà phê Buôn Hồ"
          region="Đắk Lắk"
          quantityAvailableKg={18_000}
          minOrderKg={5_000}
          unitPriceVnd={118_900}
          eudrStatus="PASS"
          reputationScore={92}
          onToggleSave={() => {}}
        />
        <TwoColumn
          asideWidth={384}
          aside={
            <QuotePanel
              unitPriceVnd={118_900}
              minOrderKg={5_000}
              availableKg={18_000}
              quantityKg="12000"
              onQuantityChange={() => {}}
              milestoneCount={3}
              onMilestoneCountChange={() => {}}
              quote={{
                totalValueVnd: 1_426_800_000,
                depositVnd: 142_680_000,
                lockPerMilestoneVnd: 475_600_000,
                maxPenaltyVnd: 71_340_000,
              }}
              onSubmit={() => {}}
            />
          }
        >
          <div className="space-y-4">
            <FilterPanel
              value={{ query: "", provinces: ["DAK_LAK"], eudrOnly: true }}
              provinceOptions={[
                { value: "DAK_LAK", label: "Đắk Lắk" },
                { value: "GIA_LAI", label: "Gia Lai" },
              ]}
              onChange={() => {}}
              onReset={() => {}}
            />
            <div className="overflow-hidden rounded-lg border border-border bg-surface divide-y divide-border-soft">
              <PlotRow name="Lô Hộ Y Blưk Niê — Cư M’gar" province="Đắk Lắk" areaHectares={3.4} eudrStatus="PASS" sourceLabel="Đa giác KML" to="/seller/plots" />
              <PlotRow name="Lô Hộ H’Hen — Buôn Hồ" province="Đắk Lắk" areaHectares={1.8} eudrStatus="VERIFYING" sourceLabel="Ghim GPS" onSelect={() => {}} />
            </div>
          </div>
        </TwoColumn>
      </section>

      <section className="space-y-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Form controls, Table, Dialog &amp; States
        </h2>
        <div className="grid grid-cols-1 gap-4 rounded-lg border border-border bg-surface p-5 md:grid-cols-2">
          <TextInput label="Tên doanh nghiệp" placeholder="HTX Cà phê Buôn Hồ" />
          <SelectDropdown
            id="demo-select"
            label="Tỉnh"
            value="DAK_LAK"
            options={[
              { value: "DAK_LAK", label: "Đắk Lắk" },
              { value: "GIA_LAI", label: "Gia Lai" },
            ]}
            onChange={() => {}}
          />
          <Textarea label="Ghi chú" placeholder="Nhập ghi chú…" />
          <div className="space-y-3">
            <Checkbox label="Xác nhận điều khoản" checked onCheckedChange={() => {}} />
            <SegmentedControl
              aria-label="Số đợt"
              options={[{ key: "1", label: "1" }, { key: "2", label: "2" }, { key: "3", label: "3" }]}
              value={segment}
              onChange={setSegment}
            />
            <OTPInput value={otp} onChange={setOtp} />
          </div>
        </div>

        <TabsUnderline
          tabs={[{ key: "overview", label: "Tổng quan" }, { key: "money", label: "Tiền" }]}
          value={tab}
          onChange={setTab}
        />

        <DataTable
          rowKey={(r) => r.id}
          rows={[{ id: "HĐ-0142", partner: "HTX Ea Kar", status: "ACTIVE" }]}
          columns={[
            { key: "id", header: "Mã HĐ", render: (r) => <span className="font-mono">{r.id}</span> },
            { key: "partner", header: "Đối tác", render: (r) => r.partner },
            { key: "status", header: "Trạng thái", render: () => <StatusBadge variant="success">Đang thực hiện</StatusBadge> },
          ]}
        />

        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <RecordCard code="HĐ-2026-0142" badge={<StatusBadge variant="locked">Tiền đã khoá</StatusBadge>} rows={[{ label: "Đối tác", value: "HTX Ea Kar" }]} />
          <div className="space-y-3">
            <SkeletonCard />
            <SkeletonRow />
            <SkeletonText />
            <Pagination page={page} totalPages={5} onPageChange={setPage} />
          </div>
        </div>

        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <EmptyState title="Chưa có hợp đồng" description="Bắt đầu bằng cách tìm nguồn hàng." actionLabel="Tìm hàng" />
          <ErrorState error={new Error("offline")} title="Không tải được dữ liệu" onRetry={() => {}} />
        </div>

        <div className="space-y-4 rounded-lg border border-border bg-surface p-5">
          <div className="flex flex-wrap items-center gap-4">
            <Avatar name="HTX Ea Kar" size={28} />
            <Avatar name="Công ty Xuất khẩu Sài Gòn" size={36} />
            <Avatar name="Ban Vận hành AgriContract" size={44} />
          </div>
          <FilterBar
            searchPlaceholder="Tìm theo mã hợp đồng, tên đối tác hoặc lô đất..."
            searchValue={filterSearch}
            onSearchChange={setFilterSearch}
            activeFilterCount={filterChips.length}
            onFilterClick={() => setSheetOpen(true)}
            chips={filterChips}
            onChipRemove={(key) =>
              setFilterChips((prev) => prev.filter((chip) => chip.key !== key))
            }
            resultsSummary="Hiển thị 12 / 12 bản ghi mẫu"
          />
        </div>

        <div className="flex flex-wrap gap-3">
          <Button onClick={() => setModalOpen(true)}>Mở Modal</Button>
          <Button variant="outline" onClick={() => setDrawerOpen(true)}>Mở Drawer</Button>
          <Button variant="outline" onClick={() => setSheetOpen(true)}>Mở BottomSheet</Button>
          <Button variant="destructive" onClick={() => setDangerOpen(true)}>Mở DangerConfirmDialog</Button>
        </div>
        <Modal open={modalOpen} onOpenChange={setModalOpen} title="Xác nhận">
          <p className="text-meta text-text-secondary">Nội dung hộp thoại.</p>
        </Modal>
        <Drawer
          open={drawerOpen}
          onOpenChange={setDrawerOpen}
          title="Chi tiết vùng trồng"
          footer={
            <Button variant="outline" onClick={() => setDrawerOpen(false)}>
              <span>Đóng</span>
            </Button>
          }
        >
          <p>Drawer trượt từ cạnh phải để xem chi tiết mà không rời trang danh sách.</p>
        </Drawer>
        <BottomSheet
          open={sheetOpen}
          onOpenChange={setSheetOpen}
          title="Bộ lọc nhanh"
          description="BottomSheet neo đáy màn hình, dùng cho bộ lọc và xác nhận trên di động."
        >
          <div className="flex justify-end gap-2">
            <Button onClick={() => setSheetOpen(false)}>
              <span>Áp dụng</span>
            </Button>
          </div>
        </BottomSheet>
        <DangerConfirmDialog
          open={dangerOpen}
          onOpenChange={setDangerOpen}
          title="Xác nhận chấm dứt"
          description="Hành động này không thể hoàn tác."
          confirmKeyword="CHẤM DỨT"
          confirmLabel="Chấm dứt hợp đồng"
          onConfirm={() => setDangerOpen(false)}
        />
      </section>
    </div>
  )
}
