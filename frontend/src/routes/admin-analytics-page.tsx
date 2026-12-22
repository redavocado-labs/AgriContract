import { useState } from "react"
import { useSearchParams } from "react-router-dom"
import {
  EscrowEffectivenessPanel,
  ForceMajeureTrendsPanel,
  TerminationReportPanel,
  UserGrowthPanel,
} from "@/features/analytics"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { isPlannedMockActive } from "@/shared/api/planned-mock"
import { Banner } from "@/shared/ui/banner"
import { TabsUnderline } from "@/shared/ui/tabs-underline"

type AnalyticsTab = "terminations" | "escrow" | "force-majeure" | "users"

/** UC53 View Analytics Reports (SRS 9.1): ADMIN only. */
export function AdminAnalyticsPage() {
  const showUserGrowthTab = isPlannedMockActive()
  const allowedTabs: AnalyticsTab[] = showUserGrowthTab
    ? ["terminations", "escrow", "force-majeure", "users"]
    : ["terminations", "escrow", "force-majeure"]
  const [searchParams, setSearchParams] = useSearchParams()
  const requested = searchParams.get("tab") as AnalyticsTab | null
  const [tab, setTab] = useState<AnalyticsTab>(
    requested && allowedTabs.includes(requested) ? requested : "terminations"
  )

  function switchTab(next: string) {
    const resolved = allowedTabs.includes(next as AnalyticsTab)
      ? (next as AnalyticsTab)
      : "terminations"
    setTab(resolved)
    setSearchParams({ tab: resolved }, { replace: true })
  }

  return (
    <AppPageShell title="Báo cáo phân tích">
      <Banner variant="info">
        Số liệu lấy từ các sự kiện hệ thống đã ghi nhận, cập nhật ngay khi có sự kiện mới.
      </Banner>
      <TabsUnderline
        tabs={[
          { key: "terminations", label: "Chấm dứt theo ngành hàng" },
          { key: "escrow", label: "Hiệu quả ký quỹ" },
          { key: "force-majeure", label: "Bất khả kháng" },
          ...(showUserGrowthTab
            ? [{ key: "users", label: "Người dùng mới" }]
            : []),
        ]}
        value={tab}
        onChange={switchTab}
        scrollable
      />
      {tab === "terminations" ? <TerminationReportPanel /> : null}
      {tab === "escrow" ? <EscrowEffectivenessPanel /> : null}
      {tab === "force-majeure" ? <ForceMajeureTrendsPanel /> : null}
      {showUserGrowthTab && tab === "users" ? <UserGrowthPanel /> : null}
    </AppPageShell>
  )
}
