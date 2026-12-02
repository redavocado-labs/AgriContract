import { KeyValueList, type KeyValueItem } from "@/shared/ui/key-value-list"
import type { Contract } from "../types/contract"
import {
  asRecord,
  formatDays,
  formatMoneyNode,
  formatNumberKg,
  formatRate,
  formatText,
} from "./contract-terms-formatters"
import { ContractTermsMetadata } from "./contract-terms-metadata"
import {
  ContractQualityTable,
  ContractScheduleTable,
} from "./contract-terms-tables"

export function ContractTerms({ contract }: { contract: Contract }) {
  const t = contract.terms
  const goods = asRecord(t.goodsTerms)
  const priceBand = asRecord(t.priceBand)
  const priceAdj = asRecord(t.priceAdjustmentRule)
  const quality = asRecord(t.qualityTerms)
  const committedSpec = asRecord(quality?.committedSpec)
  const deviationPolicy = asRecord(quality?.deviationPolicy)
  const schedule = Array.isArray(t.milestoneSchedule) ? t.milestoneSchedule : []

  const partyAndValueItems: KeyValueItem[] = [
    {
      label: "Bên mua",
      value: contract.buyerName ?? contract.buyerId,
      wrapValue: true,
    },
    {
      label: "Bên bán",
      value: contract.sellerName ?? contract.sellerId,
      wrapValue: true,
    },
    {
      label: "Hàng hóa",
      value: formatText(
        goods?.productName ?? contract.productName ?? committedSpec?.type
      ),
      wrapValue: true,
    },
    ...(committedSpec?.type
      ? [{ label: "Loại cà phê", value: formatText(committedSpec.type) }]
      : []),
    ...(goods?.cropYear
      ? [
          {
            label: "Niên vụ",
            value: [goods.cropYear, goods.harvestSeason]
              .filter(Boolean)
              .map(formatText)
              .join(" · "),
          },
        ]
      : []),
    {
      label: "Khối lượng đã giữ",
      value: formatNumberKg(contract.reservedQuantity),
    },
    {
      label: "Đơn giá chốt",
      value: formatMoneyNode(t.agreedPrice, "/ kg"),
      tone: "primary",
    },
    {
      label: "Tổng giá trị",
      value: formatMoneyNode(t.totalContractValue),
      tone: "primary",
    },
    ...(priceBand
      ? [
          {
            label: "Biên độ giá cho phép",
            value: (
              <span className="inline-flex flex-wrap items-baseline justify-end gap-1">
                {formatMoneyNode(priceBand.minimumUnitPrice)}
                <span>–</span>
                {formatMoneyNode(priceBand.maximumUnitPrice, "/ kg")}
              </span>
            ),
          },
        ]
      : []),
  ]

  const escrowAndPenaltyItems: KeyValueItem[] = [
    {
      label: "Tỷ lệ cọc bên mua",
      value: formatRate(t.buyerDepositRate),
      tone: "locked",
    },
    {
      label: "Tỷ lệ cọc bên bán",
      value: formatRate(t.sellerDepositRate),
      tone: "locked",
    },
    { label: "Tỷ lệ phạt bên mua", value: formatRate(t.buyerPenaltyRate) },
    { label: "Tỷ lệ phạt bên bán", value: formatRate(t.sellerPenaltyRate) },
    {
      label: "Tỷ lệ giải ngân sàn",
      value: formatRate(t.disputeFloorReleaseRate),
    },
    { label: "Dung sai khối lượng", value: formatRate(t.toleranceRate) },
    {
      label: "Ngưỡng phạt thiếu hụt",
      value: formatRate(t.shortfallPenaltyThreshold),
    },
  ]

  const timelineAndRuleItems: KeyValueItem[] = [
    {
      label: "Khoá tiền trước hạn giao",
      value: formatDays(t.fundingLeadBusinessDays, true),
    },
    {
      label: "Hạn bên mua xác nhận",
      value: formatDays(t.buyerConfirmWindowDays, true),
    },
    {
      label: "Hạn báo bất khả kháng",
      value: formatDays(t.forceMajeureReportWindowDays, false),
    },
    ...(priceAdj
      ? [
          { label: "Điều chỉnh giá", value: formatText(priceAdj.acceptanceMode) },
          { label: "Hạn chấp thuận giá", value: formatText(priceAdj.cutoff) },
          {
            label: "Số lần điều chỉnh / đợt",
            value: formatText(priceAdj.maximumAcceptedAdjustmentsPerMilestone),
          },
        ]
      : []),
  ]

  return (
    <section className="space-y-6" aria-label="Điều khoản hợp đồng">
      <div className="space-y-3">
        <h2 className="text-h2 font-bold text-text-primary">
          Các bên &amp; giá trị hợp đồng
        </h2>
        <KeyValueList items={partyAndValueItems} />
      </div>

      <ContractScheduleTable schedule={schedule} />
      <ContractQualityTable
        committedSpec={committedSpec}
        deviationPolicy={deviationPolicy}
      />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="flex flex-col gap-3">
          <h2 className="text-h3 font-bold text-text-primary">
            Ký quỹ &amp; chế tài
          </h2>
          <KeyValueList className="flex-1" items={escrowAndPenaltyItems} />
        </div>
        <div className="flex flex-col gap-3">
          <h2 className="text-h3 font-bold text-text-primary">
            Thời hạn &amp; điều chỉnh giá
          </h2>
          <KeyValueList className="flex-1" items={timelineAndRuleItems} />
        </div>
      </div>

      <ContractTermsMetadata contract={contract} />
    </section>
  )
}
