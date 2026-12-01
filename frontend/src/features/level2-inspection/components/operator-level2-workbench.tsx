import { useState } from "react"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { AcksTab } from "./acks-tab"
import { ManualUploadTab } from "./manual-upload-tab"
import { PendingReportsTab } from "./pending-reports-tab"

type Level2IntakeTab = "acks" | "reports" | "manual"

const tabs: { key: Level2IntakeTab; label: string }[] = [
  { key: "acks", label: "Mail xác nhận từ tổ chức" },
  { key: "reports", label: "Báo cáo chờ duyệt" },
  { key: "manual", label: "Tải lên thủ công" },
]

export function OperatorLevel2Workbench() {
  const [tab, setTab] = useState<Level2IntakeTab>("acks")

  return (
    <div className="space-y-4">
      <TabsUnderline
        tabs={tabs}
        value={tab}
        onChange={(next) => setTab(next as Level2IntakeTab)}
        scrollable
      />
      {tab === "acks" && <AcksTab />}
      {tab === "reports" && <PendingReportsTab />}
      {tab === "manual" && <ManualUploadTab />}
    </div>
  )
}
