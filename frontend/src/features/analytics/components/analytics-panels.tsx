import { useState, type ReactNode } from "react"
import { Banner } from "@/shared/ui/banner"
import { BarChartCard } from "@/shared/ui/bar-chart-card"
import { DataTable } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"
import { TextInput } from "@/shared/ui/text-input"
import { analyticsError, type TerminationReport } from "../api/analytics"
import {
  useEscrowEffectiveness,
  useForceMajeureTrends,
  useTerminationReport,
} from "../hooks/use-analytics"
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

function parseVndNumber(value: string): number {
  const n = Number(value)
  return Number.isFinite(n) ? n : 0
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

  const totals = report
    ? {
        settled: report.data.reduce((sum, r) => sum + r.totalSettled, 0),
        seller: report.data.reduce((sum, r) => sum + r.sellerBreaches, 0),
        buyer: report.data.reduce((sum, r) => sum + r.buyerBreaches, 0),
      }
    : null

  const chartRows = report
    ? report.data.map((r) => ({
        label: commodityLabel(r.commodity),
        settled: r.totalSettled,
        sellerBreaches: r.sellerBreaches,
        buyerBreaches: r.buyerBreaches,
        mutualExits: r.mutualExits,
      }))
    : []

  return (
    <section className="space-y-6" aria-label="Báo cáo chấm dứt hợp đồng theo ngành hàng">
      <YearField id="termination-year" value={yearText} onChange={setYearText} />
      <details className="text-caption text-text-secondary">
        <summary className="cursor-pointer font-semibold text-primary">Cách tính</summary>
        <p className="mt-2">
          Tính theo bên có lỗi sau phân xử, không theo bên yêu cầu chấm dứt. Tỷ lệ = số vi phạm ÷ (hoàn tất + vi phạm hai bên).
        </p>
      </details>
      <ReportState
        isPending={query.isPending}
        error={query.error}
        invalid={year === null ? "Nhập năm gồm 4 chữ số, từ 2000 đến 2100." : null}
        empty={Boolean(report) && report!.data.length === 0 && report!.withdrawnOffers === 0}
      >
        {report && totals ? (
          <>
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <StatTile label="Tổng hoàn tất" value={totals.settled} tone="ok" />
              <StatTile
                label="Tổng bên bán vi phạm"
                value={totals.seller}
                tone={totals.seller > 0 ? "warn" : undefined}
              />
              <StatTile
                label="Tổng bên mua vi phạm"
                value={totals.buyer}
                tone={totals.buyer > 0 ? "warn" : undefined}
              />
              <StatTile
                label="Đề nghị rút trước khi ký"
                value={report.withdrawnOffers}
                note="Chưa thành hợp đồng"
              />
            </div>

            {report.data.length > 0 ? (
              <>
                <BarChartCard
                  title="Kết quả hợp đồng theo ngành hàng"
                  description="So sánh số lượng hợp đồng hoàn tất, vi phạm theo bên có lỗi và thoả thuận dừng."
                  data={chartRows}
                  series={[
                    { dataKey: "settled", name: "Hoàn tất", color: "var(--color-primary)" },
                    { dataKey: "sellerBreaches", name: "Bên bán vi phạm", color: "var(--color-danger)" },
                    { dataKey: "buyerBreaches", name: "Bên mua vi phạm", color: "var(--color-warning)" },
                    { dataKey: "mutualExits", name: "Thoả thuận dừng", color: "var(--color-info)" },
                  ]}
                  height={260}
                />
                <DataTable<TerminationRow>
                  stackBelow="md"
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
              </>
            ) : (
              <EmptyState title={NO_DATA} description="Năm này chưa có hợp đồng nào hoàn tất hoặc chấm dứt." />
            )}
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

  const chartData = metrics
    ? [
        { label: "Đã khoá", value: parseVndNumber(metrics.totalLockedVolume) },
        { label: "Thực chi", value: parseVndNumber(metrics.totalActualDisbursed) },
        { label: "Chênh lệch", value: parseVndNumber(metrics.totalShortfallDelta) },
        { label: "Bất khả kháng", value: parseVndNumber(metrics.forceMajeureImpact) },
      ]
    : []

  return (
    <section className="space-y-6" aria-label="Báo cáo hiệu quả ký quỹ">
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
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
              <StatTile label="Số đợt đã kết thúc trong tháng" value={metrics.milestoneCount} />
              <StatTile label="Tổng tiền đã khoá" value={formatSignedVnd(metrics.totalLockedVolume)} />
              <StatTile label="Tổng tiền thực chi" value={formatSignedVnd(metrics.totalActualDisbursed)} tone="ok" />
              <StatTile label="Chênh lệch khoá − thực chi" value={formatSignedVnd(metrics.totalShortfallDelta)} />
              <StatTile label="Hiệu quả ký quỹ (thực chi ÷ đã khoá)" value={formatRate(metrics.escrowEfficiencyRate)} tone="ok" />
              <StatTile label="Chênh lệch do bất khả kháng" value={formatSignedVnd(metrics.forceMajeureImpact)} />
            </div>
            <BarChartCard
              title="Dòng tiền ký quỹ trong tháng"
              description="So sánh tổng tiền đã khoá, thực chi, chênh lệch và ảnh hưởng bất khả kháng (VNĐ)."
              data={chartData}
              valueFormatter={(v) => formatSignedVnd(v.toFixed(2))}
              yAxisWidth={120}
              height={260}
            />
          </>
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

  const monthData = report
    ? report.byMonth.map((m) => ({
        label: monthLabel(m.month),
        value: m.incidents,
      }))
    : []

  const commodityData = report
    ? Object.entries(report.byCommodity).map(([commodity, incidents]) => ({
        label: commodityLabel(commodity),
        value: incidents,
      }))
    : []

  return (
    <section className="space-y-6" aria-label="Xu hướng bất khả kháng">
      <YearField id="force-majeure-year" value={yearText} onChange={setYearText} />
      <ReportState
        isPending={query.isPending}
        error={query.error}
        invalid={year === null ? "Nhập năm gồm 4 chữ số, từ 2000 đến 2100." : null}
        empty={report?.totalIncidents === 0}
      >
        {report ? (
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <StatTile label="Số đợt được duyệt bất khả kháng" value={report.totalIncidents} />
              <StatTile
                label="Tháng cao điểm"
                value={report.peakMonths.map(monthLabel).join(", ") || "—"}
                tone="warn"
              />
            </div>
            <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
              <BarChartCard
                className="lg:col-span-2"
                aria-label="Số đợt bất khả kháng theo tháng"
                title="Số đợt bất khả kháng theo tháng"
                description="Cột màu cam đánh dấu các tháng cao điểm trong năm."
                data={monthData}
                highlightLabels={report.peakMonths.map(monthLabel)}
                height={260}
              />
              <BarChartCard
                aria-label="Theo ngành hàng"
                title="Phân bổ theo ngành hàng"
                description="Số đợt bất khả kháng theo từng loại nông sản."
                data={commodityData}
                height={260}
              />
            </div>
          </>
        ) : null}
      </ReportState>
    </section>
  )
}
