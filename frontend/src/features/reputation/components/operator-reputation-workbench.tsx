import { useState } from "react"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { ActiveLocksTab } from "./active-locks-tab"
import { AmlPairsTab } from "./aml-pairs-tab"
import { MyProposalsTab } from "./my-proposals-tab"

type ReputationOpTab = "locks" | "aml" | "mine"

const tabs: { key: ReputationOpTab; label: string }[] = [
  { key: "locks", label: "Khoá uy tín đang hiệu lực" },
  { key: "aml", label: "Cặp giao dịch rủi ro" },
  { key: "mine", label: "Đề xuất của tôi" },
]

export function OperatorReputationWorkbench() {
  const [tab, setTab] = useState<ReputationOpTab>("locks")

  return (
    <div className="space-y-4">
      <TabsUnderline
        tabs={tabs}
        value={tab}
        onChange={(next) => setTab(next as ReputationOpTab)}
        scrollable
      />
      {tab === "locks" && <ActiveLocksTab />}
      {tab === "aml" && <AmlPairsTab />}
      {tab === "mine" && <MyProposalsTab />}
    </div>
  )
}
