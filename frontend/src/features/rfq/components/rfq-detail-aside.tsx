import { vietnamTime } from "@/shared/lib/vietnam-time"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { RfqResponse } from "../api/rfq"
import { formatKg, formatPercent } from "../lib/presentation"

interface RfqDetailAsideProps {
  rfq: RfqResponse
  provincesText: string
}

export function RfqDetailAside({ rfq, provincesText }: RfqDetailAsideProps) {
  return (
    <>
      <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
        <h2 className="text-h2 font-bold text-text-primary">
          Thông số yêu cầu
        </h2>
        <KeyValueList
          variant="plain"
          items={[
            {
              stackOnNarrow: false,
              label: "Giá trần mục tiêu",
              value: (
                <span>
                  <MoneyDisplay
                    amount={Number(rfq.priceCeiling)}
                    sign="neutral"
                    emphasis="inherit"
                  />
                  /kg
                </span>
              ),
              tone: "primary",
            },
            {
              stackOnNarrow: false,
              label: "Độ ẩm tối đa",
              value: formatPercent(rfq.maxMoisturePercent),
            },
            {
              stackOnNarrow: false,
              label: "Tạp chất tối đa",
              value: formatPercent(rfq.maxForeignMatterPercent),
            },
            {
              stackOnNarrow: false,
              label: "Đen vỡ tối đa",
              value: formatPercent(rfq.maxBlackBrokenBeansPercent),
            },
            { label: "Tỉnh ưu tiên", value: provincesText },
            {
              stackOnNarrow: false,
              label: "Cần hàng trước",
              value: vietnamTime(rfq.needByDate),
            },
            ...(rfq.expiresAt
              ? [
                  {
                    stackOnNarrow: false,
                    label: "Hạn yêu cầu",
                    value: vietnamTime(rfq.expiresAt.slice(0, 10)),
                  },
                ]
              : []),
          ]}
        />
      </section>

      <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
        <h2 className="text-h2 font-bold text-text-primary">
          Tiến độ đặt hàng
        </h2>
        <KeyValueList
          variant="plain"
          items={[
            { stackOnNarrow: false, label: "Khối lượng cần", value: formatKg(rfq.quantityKg) },
            {
              stackOnNarrow: false,
              label: "Đang gửi đề nghị",
              value: formatKg(rfq.offeredQuantityKg),
            },
            {
              stackOnNarrow: false,
              label: "Đã ký hợp đồng",
              value: formatKg(rfq.signedQuantityKg),
              tone: "ok",
            },
          ]}
        />
      </section>
    </>
  )
}
