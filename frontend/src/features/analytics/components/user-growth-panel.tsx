import { useMemo } from "react"
import { useQuery } from "@tanstack/react-query"

import { BarChartCard } from "@/shared/ui/bar-chart-card"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { LineChartCard } from "@/shared/ui/line-chart-card"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"
import { fetchUserGrowthReport } from "../api/user-growth-planned"
import { formatRate } from "../lib/format"

/**
 * New user registration trend (buyer & seller) with Recharts cards.
 * Calls GET /api/v1/analytics/user-growth (planned — served by MSW in DEV).
 */
export function UserGrowthPanel() {
  const year = new Date().getFullYear()
  const query = useQuery({
    queryKey: ["analytics", "user-growth", year],
    queryFn: ({ signal }) => fetchUserGrowthReport(year, signal),
  })

  const report = query.data
  const byMonth = useMemo(() => report?.byMonth ?? [], [report])

  const totals = useMemo(() => {
    const buyers = byMonth.reduce((sum, m) => sum + m.buyers, 0)
    const sellers = byMonth.reduce((sum, m) => sum + m.sellers, 0)
    const verified = byMonth.reduce((sum, m) => sum + m.verifiedKyc, 0)
    const total = buyers + sellers
    const latest = byMonth[byMonth.length - 1]
    const previous = byMonth[byMonth.length - 2]
    const latestTotal = latest ? latest.buyers + latest.sellers : 0
    const prevTotal = previous ? previous.buyers + previous.sellers : 0
    const delta = latestTotal - prevTotal
    const avg = byMonth.length > 0 ? Math.round(total / byMonth.length) : 0
    return {
      buyers,
      sellers,
      total,
      kycRate: total > 0 ? verified / total : null,
      latestTotal,
      delta,
      avg,
    }
  }, [byMonth])

  if (query.isPending) {
    return (
      <section className="space-y-6" aria-label="Người dùng đăng ký mới">
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          <Skeleton className="h-24 w-full rounded-lg" />
          <Skeleton className="h-24 w-full rounded-lg" />
          <Skeleton className="h-24 w-full rounded-lg" />
          <Skeleton className="h-24 w-full rounded-lg" />
        </div>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          <Skeleton className="h-72 w-full rounded-lg" />
          <Skeleton className="h-72 w-full rounded-lg" />
        </div>
      </section>
    )
  }

  if (query.isError) {
    return <ErrorState error={query.error} onRetry={() => void query.refetch()} />
  }

  if (byMonth.length === 0) {
    return (
      <EmptyState
        title="Chưa có dữ liệu đăng ký mới"
        description={`Chưa có số liệu đăng ký người dùng cho năm ${year}.`}
      />
    )
  }

  const trendData = byMonth.map((m) => ({
    label: m.month,
    value: m.buyers + m.sellers,
  }))

  const roleBreakdownData = byMonth.map((m) => ({
    label: m.month,
    buyers: m.buyers,
    sellers: m.sellers,
  }))

  return (
    <section className="space-y-6" aria-label="Người dùng đăng ký mới">
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile label="Tổng đăng ký mới (6 tháng)" value={totals.total} />
        <StatTile label="Bên mua mới" value={totals.buyers} />
        <StatTile label="Bên bán mới" value={totals.sellers} />
        <StatTile label="Tỷ lệ đã duyệt hồ sơ" value={formatRate(totals.kycRate)} tone="ok" />
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <LineChartCard
          title="Xu hướng đăng ký mới theo tháng"
          description="Tổng số tài khoản doanh nghiệp mới đăng ký trong 6 tháng gần nhất."
          currentValue={totals.latestTotal}
          averageValue={totals.avg}
          trendLabel={totals.delta >= 0 ? `+${totals.delta}` : String(totals.delta)}
          data={trendData}
          height={260}
        />
        <BarChartCard
          title="Phân bổ theo vai trò"
          description="So sánh số lượng bên mua và bên bán đăng ký từng tháng."
          data={roleBreakdownData}
          series={[
            { dataKey: "buyers", name: "Bên mua", color: "var(--color-primary)" },
            { dataKey: "sellers", name: "Bên bán", color: "var(--color-info)" },
          ]}
          height={260}
        />
      </div>
    </section>
  )
}
