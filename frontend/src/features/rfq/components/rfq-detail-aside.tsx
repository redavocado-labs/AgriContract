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
          items={[
            {
              label: "Giá trần mục tiêu",
              value: (
                <MoneyDisplay
                  amount={Number(rfq.priceCeiling)}
                  sign="neutral"
                />
              ),
              tone: "primary",
            },
            {
              label: "Độ ẩm tối đa",
              value: formatPercent(rfq.maxMoisturePercent),
            },
            {
              label: "Tạp chất tối đa",
              value: formatPercent(rfq.maxForeignMatterPercent),
            },
            {
              label: "Đen vỡ tối đa",
              value: formatPercent(rfq.maxBlackBrokenBeansPercent),
            },
            { label: "Tỉnh ưu tiên", value: provincesText },
            {
              label: "Cần hàng trước",
              value: vietnamTime(rfq.needByDate),
            },
            ...(rfq.expiresAt
              ? [
                  {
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
          items={[
            { label: "Khối lượng cần", value: formatKg(rfq.quantityKg) },
            {
              label: "Đang gửi đề nghị",
              value: formatKg(rfq.offeredQuantityKg),
            },
            {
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
