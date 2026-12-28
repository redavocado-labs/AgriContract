import type { ReactNode } from "react"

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
import { vietnamTime } from "../types/presentation"
import { ContractTermsMetadata } from "./contract-terms-metadata"
import {
  ContractQualityTable,
  ContractScheduleTable,
} from "./contract-terms-tables"

/** 92000.00 -> "92.000": band notes sit in a narrow tile, so no decimals or currency per number. */
function compactVnd(value: unknown): string {
  const num = Number(value)
  return Number.isFinite(num)
    ? new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 }).format(num)
    : "—"
}

export function ContractTerms({ contract }: { contract: Contract }) {
  const t = contract.terms
  const goods = asRecord(t.goodsTerms)
  const priceBand = asRecord(t.priceBand)
  const priceAdj = asRecord(t.priceAdjustmentRule)
  const quality = asRecord(t.qualityTerms)
  const committedSpec = asRecord(quality?.committedSpec)
  const deviationPolicy = asRecord(quality?.deviationPolicy)
  const schedule = Array.isArray(t.milestoneSchedule) ? t.milestoneSchedule : []

  const goodsItems: KeyValueItem[] = [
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
  ]

  const summary: Array<{ label: string; value: ReactNode; note?: ReactNode }> = [
    { label: "Tổng giá trị", value: formatMoneyNode(t.totalContractValue) },
    {
      label: "Đơn giá chốt",
      value: formatMoneyNode(t.agreedPrice, "/ kg"),
      note: priceBand
        ? `Biên độ ${compactVnd(priceBand.minimumUnitPrice)} – ${compactVnd(priceBand.maximumUnitPrice)} ₫`
        : undefined,
    },
    {
      label: "Khối lượng đã giữ",
      value: formatNumberKg(contract.reservedQuantity),
    },
    {
      label: "Giao từ",
      value: (() => {
        const first = asRecord(schedule[0])?.expectedDeliveryDate
        return typeof first === "string" ? vietnamTime(first) : "—"
      })(),
      note: schedule.length > 0 ? `${schedule.length} đợt` : undefined,
    },
  ]

  const parties = [
    { label: "Bên mua", name: contract.buyerName, id: contract.buyerId },
    { label: "Bên bán", name: contract.sellerName, id: contract.sellerId },
  ]

  const sanctionRows = [
    {
      label: "Tỷ lệ cọc",
      buyer: formatRate(t.buyerDepositRate),
      seller: formatRate(t.sellerDepositRate),
    },
    {
      label: "Tỷ lệ phạt",
      buyer: formatRate(t.buyerPenaltyRate),
      seller: formatRate(t.sellerPenaltyRate),
    },
  ]

  const escrowAndPenaltyItems: KeyValueItem[] = [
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
      <div className="grid grid-cols-2 gap-px overflow-hidden rounded-lg border border-border bg-border-soft lg:grid-cols-4">
        {summary.map((item) => (
          <div key={item.label} className="min-w-0 bg-surface p-4">
            <div className="text-caption text-text-muted">{item.label}</div>
            <div className="truncate text-h3 font-bold text-primary tabular-nums">
              {item.value}
            </div>
            {item.note ? (
              <div className="mt-0.5 truncate text-caption whitespace-nowrap text-text-secondary tabular-nums">
                {item.note}
              </div>
            ) : null}
          </div>
        ))}
      </div>

      <div className="space-y-3">
        <h2 className="text-h2 font-bold text-text-primary">
          Các bên &amp; hàng hóa
        </h2>
        <div className="grid grid-cols-1 gap-px overflow-hidden rounded-lg border border-border bg-border-soft lg:grid-cols-3">
          {parties.map((party) => (
            <div key={party.label} className="min-w-0 bg-surface p-4">
              <div className="text-caption text-text-muted">{party.label}</div>
              <div className="mt-1 text-body-sm font-semibold break-words text-text-primary">
                {party.name ?? `Tổ chức ${party.id.slice(0, 8)}`}
              </div>
            </div>
          ))}
          <div className="min-w-0 bg-surface p-4">
            <div className="text-caption text-text-muted">Hàng hóa</div>
            <div className="mt-1 text-body-sm font-semibold break-words text-text-primary">
              {goodsItems[0]?.value}
            </div>
            {goodsItems.slice(1).map((item) => (
              <div key={item.label} className="mt-1 text-caption text-text-secondary">
                {`${item.label}: ${String(item.value)}`}
              </div>
            ))}
          </div>
        </div>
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
          <div className="flex-1 overflow-hidden rounded-lg border border-border bg-surface py-2">
            <table className="w-full border-collapse text-left text-meta">
              <thead>
                <tr className="border-b border-border-soft text-text-muted">
                  <th className="py-3 pr-4 pl-5 font-medium" scope="col">
                    <span className="sr-only">Khoản</span>
                  </th>
                  <th className="w-24 px-4 py-3 text-right font-medium" scope="col">
                    Bên mua
                  </th>
                  <th className="w-24 py-3 pr-5 pl-4 text-right font-medium" scope="col">
                    Bên bán
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border-soft">
                {sanctionRows.map((row) => (
                  <tr key={row.label}>
                    <th
                      className="py-3 pr-4 pl-5 font-normal text-text-secondary"
                      scope="row"
                    >
                      {row.label}
                    </th>
                    <td className="px-4 py-3 text-right font-semibold whitespace-nowrap text-locked tabular-nums">
                      {row.buyer}
                    </td>
                    <td className="py-3 pr-5 pl-4 text-right font-semibold whitespace-nowrap text-locked tabular-nums">
                      {row.seller}
                    </td>
                  </tr>
                ))}
                {escrowAndPenaltyItems.map((item) => (
                  <tr key={item.label}>
                    <th
                      className="py-3 pr-4 pl-5 font-normal text-text-secondary"
                      scope="row"
                    >
                      {item.label}
                    </th>
                    <td
                      colSpan={2}
                      className="py-3 pr-5 pl-4 text-right whitespace-nowrap text-text-primary tabular-nums"
                    >
                      {item.value}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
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
