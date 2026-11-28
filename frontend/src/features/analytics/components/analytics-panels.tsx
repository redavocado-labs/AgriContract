import { useState, type ReactNode } from "react"
import { Banner } from "@/shared/ui/banner"
import { DataTable } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { HorizontalBarList } from "@/shared/ui/horizontal-bar-list"
import { MetricCard } from "@/shared/ui/metric-card"
import { Skeleton } from "@/shared/ui/skeleton"
import { TextInput } from "@/shared/ui/text-input"
import { analyticsError, type TerminationReport } from "../api/analytics"
import { useEscrowEffectiveness, useForceMajeureTrends, useTerminationReport } from "../hooks/use-analytics"
import {
  commodityLabel,
  formatRate,
  formatSignedVnd,
  monthLabel,
  parseMonthInput,
  parseYearInput,
} from "../lib/format"

/** MSG36 (SRS): a report with no data. */
const NO_DATA = "Không có dữ liệu khớp bộ lọc."

function currentYear() {
  return String(new Date().getFullYear())
}

function currentMonth() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`
}

function ReportState({
  isPending,
  error,
  invalid,
  empty,
  children,
}: {
  isPending: boolean
  error: unknown
  invalid: string | null
  empty: boolean
  children: ReactNode
}) {
  if (invalid) return <Banner variant="warning">{invalid}</Banner>
  if (error) return <Banner variant="danger">{analyticsError(error)}</Banner>
  if (isPending) return <Skeleton className="h-40 w-full" aria-label="Đang tải báo cáo" />
  if (empty) return <EmptyState title={NO_DATA} description="Chọn khoảng thời gian khác để xem báo cáo." />
  return <>{children}</>
}

function YearField({ id, value, onChange }: { id: string; value: string; onChange: (v: string) => void }) {
  return (
    <TextInput
      id={id}
      label="Năm"
      required
      inputMode="numeric"
      maxLength={4}
      value={value}
      onChange={(e) => onChange(e.target.value.trim())}
      containerClassName="max-w-40"
    />
  )
}

type TerminationRow = TerminationReport["data"][number]

/** SRS 9.1.1 Termination Report by Commodity. */
export function TerminationReportPanel() {
  const [yearText, setYearText] = useState(currentYear)
  const year = parseYearInput(yearText)
  const query = useTerminationReport(year)
  const report = query.data

  return (
    <section className="space-y-4" aria-label="Báo cáo chấm dứt hợp đồng theo ngành hàng">
      <YearField id="termination-year" value={yearText} onChange={setYearText} />
      <p className="text-[13px] text-text-secondary">
        Vi phạm được tính theo bên có lỗi sau phân xử, không theo bên yêu cầu chấm dứt. Hai bên thoả thuận dừng và
        chấm dứt không do lỗi (bất khả kháng, không kích hoạt được) báo riêng, không vào tỷ lệ vi phạm.
        Tỷ lệ = số vi phạm ÷ (hoàn tất + vi phạm của bán + vi phạm của mua).
      </p>
      <ReportState
        isPending={query.isPending}
        error={query.error}
        invalid={year === null ? "Nhập năm gồm 4 chữ số, từ 2000 đến 2100." : null}
        empty={Boolean(report) && report!.data.length === 0 && report!.withdrawnOffers === 0}
      >
        {report ? (
          <>
            {report.data.length > 0 ? (
              <DataTable<TerminationRow>
                rowKey={(r) => r.commodity}
                rows={report.data}
                columns={[
                  { key: "commodity", header: "Ngành hàng", width: "1.2fr", render: (r) => commodityLabel(r.commodity) },
                  { key: "settled", header: "Hoàn tất", align: "right", render: (r) => r.totalSettled },
                  { key: "seller", header: "Bên bán vi phạm", align: "right", render: (r) => r.sellerBreaches },
                  { key: "buyer", header: "Bên mua vi phạm", align: "right", render: (r) => r.buyerBreaches },
                  { key: "mutual", header: "Thoả thuận dừng", align: "right", render: (r) => r.mutualExits },
                  { key: "noFault", header: "Không do lỗi", align: "right", render: (r) => r.noFaultExits },
                  { key: "sellerRate", header: "Tỷ lệ bán vi phạm", align: "right", render: (r) => formatRate(r.sellerBreachRate) },
                  { key: "buyerRate", header: "Tỷ lệ mua vi phạm", align: "right", render: (r) => formatRate(r.buyerBreachRate) },
                ]}
              />
            ) : (
              <EmptyState title={NO_DATA} description="Năm này chưa có hợp đồng nào hoàn tất hoặc chấm dứt." />
            )}
            <p className="text-[13px] text-text-secondary">
              Offer rút trước khi ký trong năm: <strong>{report.withdrawnOffers}</strong> (chưa thành hợp đồng, không
              tính là chấm dứt).
            </p>
          </>
        ) : null}
      </ReportState>
    </section>
  )
}

/** SRS 9.1.2 Escrow Effectiveness Report. */
export function EscrowEffectivenessPanel() {
  const [monthText, setMonthText] = useState(currentMonth)
  const month = parseMonthInput(monthText)
  const query = useEscrowEffectiveness(month)
  const metrics = query.data?.metrics

  return (
    <section className="space-y-4" aria-label="Báo cáo hiệu quả ký quỹ">
      <TextInput
        id="escrow-month"
        label="Tháng"
        required
        type="month"
        value={monthText}
        onChange={(e) => setMonthText(e.target.value)}
        containerClassName="max-w-52"
      />
      <ReportState
        isPending={query.isPending}
        error={query.error}
        invalid={month === null ? "Chọn tháng theo dạng YYYY-MM, năm từ 2000 đến 2100." : null}
        empty={metrics?.milestoneCount === 0}
      >
        {metrics ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <MetricCard label="Số đợt đã kết thúc trong tháng" value={metrics.milestoneCount} />
            <MetricCard label="Tổng tiền đã khoá" value={formatSignedVnd(metrics.totalLockedVolume)} />
            <MetricCard label="Tổng tiền thực chi" value={formatSignedVnd(metrics.totalActualDisbursed)} />
            <MetricCard label="Chênh lệch khoá − thực chi" value={formatSignedVnd(metrics.totalShortfallDelta)} />
            <MetricCard label="Hiệu quả ký quỹ (thực chi ÷ đã khoá)" value={formatRate(metrics.escrowEfficiencyRate)} />
            <MetricCard label="Chênh lệch do bất khả kháng" value={formatSignedVnd(metrics.forceMajeureImpact)} />
          </div>
        ) : null}
      </ReportState>
    </section>
  )
}

/** SRS 9.1.3 Force Majeure Trends. */
export function ForceMajeureTrendsPanel() {
  const [yearText, setYearText] = useState(currentYear)
  const year = parseYearInput(yearText)
  const query = useForceMajeureTrends(year)
  const report = query.data

  return (
    <section className="space-y-4" aria-label="Xu hướng bất khả kháng">
      <YearField id="force-majeure-year" value={yearText} onChange={setYearText} />
      <ReportState
        isPending={query.isPending}
        error={query.error}
        invalid={year === null ? "Nhập năm gồm 4 chữ số, từ 2000 đến 2100." : null}
        empty={report?.totalIncidents === 0}
      >
        {report ? (
          <>
            <div className="grid gap-3 sm:grid-cols-2">
              <MetricCard label="Số đợt được duyệt bất khả kháng" value={report.totalIncidents} />
              <MetricCard
                label="Tháng cao điểm"
                value={report.peakMonths.map(monthLabel).join(", ") || "—"}
              />
            </div>
            <div
              className="rounded-md border-[0.5px] border-border bg-surface px-6 py-5"
              role="group"
              aria-label="Số đợt bất khả kháng theo tháng"
            >
              <div className="mb-3 text-[15px] font-medium text-text-primary">Số đợt bất khả kháng theo tháng</div>
              <HorizontalBarList
                items={report.byMonth.map((m) => {
                  const peak = Math.max(...report.byMonth.map((x) => x.incidents))
                  return {
                    key: m.month,
                    label: monthLabel(m.month),
                    value: Math.round((m.incidents / peak) * 100),
                    displayValue: String(m.incidents),
                    warning: report.peakMonths.includes(m.month),
                  }
                })}
              />
            </div>
            <ul className="space-y-1 text-sm text-text-primary" aria-label="Theo ngành hàng">
              {Object.entries(report.byCommodity).map(([commodity, n]) => (
                <li key={commodity}>
                  {commodityLabel(commodity)}: <strong>{n}</strong>
                </li>
              ))}
            </ul>
          </>
        ) : null}
      </ReportState>
    </section>
  )
}
