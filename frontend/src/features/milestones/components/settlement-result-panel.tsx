import { vietnamTime } from "@/shared/lib/vietnam-time"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { MilestoneDetail } from "../api/milestones"
import { displayKg } from "../lib/milestone-consent"
import { settlementPathLabel } from "../lib/presentation"
import { Panel } from "./milestone-parts"

export function SettlementResult({ detail }: { detail: MilestoneDetail }) {
  const s = detail.settlement
  if (!s)
    return (
      <Panel
        title="Đã tất toán"
        description="Hệ thống chưa trả về chi tiết tất toán. Tải lại sau ít phút."
      >
        <span />
      </Panel>
    )
  const d = detail.sellerDeclaration
  const r = detail.buyerReceipt
  return (
    <Panel
      title="Kết quả tất toán"
      description={`${settlementPathLabel[s.path]} · ${vietnamTime(s.settledAt)}`}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="rounded-md border border-border bg-page-bg p-4">
          <p className="text-sm text-text-secondary">Giải ngân cho bên bán</p>
          <MoneyDisplay
            amount={s.sellerAmount}
            sign={Number(s.sellerAmount) > 0 ? "positive" : "neutral"}
            emphasis="large"
          />
        </div>
        <div className="rounded-md border border-border bg-page-bg p-4">
          <p className="text-sm text-text-secondary">Hoàn về bên mua</p>
          <MoneyDisplay amount={s.buyerRefundAmount} emphasis="large" />
        </div>
      </div>
      <KeyValueList
        variant="plain"
        items={[
          ...(d
            ? [
                {
                  label: "Bên bán khai",
                  value: `${displayKg(d.sellerDeclaredWeight)} kg`,
                },
              ]
            : []),
          ...(r
            ? [
                {
                  label: "Bên mua cân",
                  value: `${displayKg(r.buyerReceivedWeight)} kg`,
                },
              ]
            : []),
          {
            label: "Khối lượng tính tiền",
            value:
              s.billableQuantityKg == null
                ? "Tính theo số tiền"
                : `${displayKg(s.billableQuantityKg, 4)} kg`,
          },
          {
            label: "Đơn giá",
            value: (
              <MoneyDisplay
                amount={detail.milestone.effectiveUnitPrice}
                unit="₫/kg"
                className="text-sm"
              />
            ),
          },
          ...(detail.milestone.batchAmount
            ? [
                {
                  label: "Tiền đã khoá của đợt",
                  value: (
                    <MoneyDisplay
                      amount={detail.milestone.batchAmount}
                      className="text-sm"
                    />
                  ),
                },
              ]
            : []),
        ]}
      />
    </Panel>
  )
}
