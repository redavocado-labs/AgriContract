import { useState } from "react"
import { useSearchParams } from "react-router-dom"
import {
  EscrowEffectivenessPanel,
  ForceMajeureTrendsPanel,
  TerminationReportPanel,
} from "@/features/analytics"
import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { Banner } from "@/shared/ui/banner"
import { TabsUnderline } from "@/shared/ui/tabs-underline"

type AnalyticsTab = "terminations" | "escrow" | "force-majeure"
const TABS: AnalyticsTab[] = ["terminations", "escrow", "force-majeure"]

/** UC53 View Analytics Reports (SRS 9.1): ADMIN only. */
export function AdminAnalyticsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const requested = searchParams.get("tab") as AnalyticsTab | null
  const [tab, setTab] = useState<AnalyticsTab>(requested && TABS.includes(requested) ? requested : "terminations")

  function switchTab(next: string) {
    const resolved = TABS.includes(next as AnalyticsTab) ? (next as AnalyticsTab) : "terminations"
    setTab(resolved)
    setSearchParams({ tab: resolved }, { replace: true })
  }

  return (
    <ContractsLayout title="Báo cáo phân tích" crumbs={[{ label: "Báo cáo phân tích" }]}>
      <Banner variant="info">
        Số liệu lấy từ các sự kiện hệ thống đã ghi nhận, cập nhật ngay khi có sự kiện mới.
      </Banner>
      <TabsUnderline
        tabs={[
          { key: "terminations", label: "Chấm dứt theo ngành hàng" },
          { key: "escrow", label: "Hiệu quả ký quỹ" },
          { key: "force-majeure", label: "Bất khả kháng" },
        ]}
        value={tab}
        onChange={switchTab}
        scrollable
      />
      {tab === "terminations" ? <TerminationReportPanel /> : null}
      {tab === "escrow" ? <EscrowEffectivenessPanel /> : null}
      {tab === "force-majeure" ? <ForceMajeureTrendsPanel /> : null}
    </ContractsLayout>
  )
}
