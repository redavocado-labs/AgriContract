import { vietnamTime } from "@/shared/lib/vietnam-time"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MilestoneTimeline } from "@/shared/ui/milestone-timeline"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { MilestoneDetail } from "../api/milestones"
import { displayKg } from "../lib/milestone-consent"
import { fundingLabel, milestoneTimeline } from "../lib/presentation"
import { Panel } from "./milestone-parts"

export function MilestoneDetailAside({ detail }: { detail: MilestoneDetail }) {
  const m = detail.milestone
  return (
    <>
      <Panel title="Thông tin đợt">
        <KeyValueList
          variant="plain"
          items={[
            {
              stackOnNarrow: false,
              label: "Khối lượng cam kết",
              value: (
                <span className="font-mono">
                  {displayKg(m.committedQuantity)} kg
                </span>
              ),
            },
            {
              stackOnNarrow: false,
              label: "Đơn giá",
              value: (
                <MoneyDisplay
                  amount={m.effectiveUnitPrice}
                  unit="₫/kg"
                  className="text-sm"
                />
              ),
            },
            {
              stackOnNarrow: false,
              label: "Tiền đợt",
              value: m.batchAmount ? (
                <MoneyDisplay amount={m.batchAmount} className="text-sm" />
              ) : (
                "Chưa chốt"
              ),
            },
            { stackOnNarrow: false, label: "Khoá tiền", value: fundingLabel[m.fundingStatus] },
            {
              stackOnNarrow: false,
              label: "Ngày giao dự kiến",
              value: vietnamTime(m.expectedDeliveryDate),
            },
            {
              stackOnNarrow: false,
              label: "Hạn giao cuối",
              value: vietnamTime(m.effectiveDeliveryDeadline),
            },
          ]}
        />
      </Panel>
      <Panel title="Tiến trình đợt giao">
        <MilestoneTimeline nodes={milestoneTimeline(detail)} />
      </Panel>
    </>
  )
}
