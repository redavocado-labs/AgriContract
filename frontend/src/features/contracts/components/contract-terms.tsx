import type { ReactNode } from "react"

import { KeyValueList, type KeyValueItem } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { Contract, Fields } from "../types/contract"
import { decimalMoney, vietnamTime } from "../types/presentation"

const labels: Record<string, string> = {
  agreedPrice: "Đơn giá",
  totalContractValue: "Tổng giá trị hợp đồng",
  currency: "Tiền tệ",
  milestoneSchedule: "Lịch giao hàng cam kết",
  milestoneIndex: "Đợt giao",
  committedQuantity: "Khối lượng cam kết (kg)",
  expectedDeliveryDate: "Ngày giao dự kiến",
  graceDays: "Gia hạn (ngày làm việc)",
  qualityTerms: "Điều kiện chất lượng",
  committedSpec: "Chất lượng cam kết",
  deviationPolicy: "Chính sách sai lệch",
  commodity: "Hàng hóa",
  type: "Loại cà phê",
  moisturePercent: "Độ ẩm",
  foreignMatterPercent: "Tạp chất",
  blackBrokenBeansPercent: "Hạt đen vỡ",
  direction: "Chiều đánh giá",
  tolerance: "Ngưỡng dung sai",
  penalty: "Ngưỡng điều chỉnh",
  reject: "Ngưỡng từ chối",
  discountRate: "Tỷ lệ giảm giá",
  rejectOnMismatch: "Từ chối nếu không khớp",
  deliveryTerms: "Điều khoản giao nhận",
  deliveryResponsibility: "Trách nhiệm giao hàng",
  riskTransferPoint: "Chuyển rủi ro",
  titleTransferPoint: "Chuyển quyền sở hữu",
  transportCostBearer: "Phí vận chuyển",
  unloadingCostBearer: "Phí dỡ hàng",
  inspectionTerms: "Điều khoản kiểm định",
  requirement: "Yêu cầu kiểm định",
  requiredTier: "Cấp kiểm định",
  reportDueBusinessDays: "Hạn báo cáo",
  inspectionCostResponsibility: "Phí kiểm định",
  priceBand: "Biên độ giá",
  minimumUnitPrice: "Giá thấp nhất",
  maximumUnitPrice: "Giá cao nhất",
  priceAdjustmentRule: "Quy tắc điều chỉnh giá",
  acceptanceMode: "Cơ chế chấp thuận",
  cutoff: "Hạn chấp thuận",
  maximumAcceptedAdjustmentsPerMilestone: "Số lần điều chỉnh / đợt",
  toleranceRate: "Tỷ lệ dung sai khối lượng",
  shortfallPenaltyThreshold: "Ngưỡng thiếu hụt phạt",
  buyerPenaltyRate: "Tỷ lệ phạt bên mua",
  sellerPenaltyRate: "Tỷ lệ phạt bên bán",
  forceMajeureReportWindowDays: "Hạn báo bất khả kháng",
  buyerConfirmWindowDays: "Hạn bên mua xác nhận",
  fundingLeadBusinessDays: "Khoá tiền trước hạn giao",
  buyerDepositRate: "Tỷ lệ cọc bên mua",
  sellerDepositRate: "Tỷ lệ cọc bên bán",
  disputeFloorReleaseRate: "Tỷ lệ giải ngân sàn",
  level2InspectorOrg: "Tổ chức giám định cấp 2",
  legalProfile: "Điều kiện pháp lý",
  governingLaw: "Luật áp dụng",
  contractType: "Loại hợp đồng",
  maxContractualPenaltyRate: "Mức phạt tối đa",
  damagesPolicy: "Chính sách bồi thường",
  goodsTerms: "Hàng hóa theo hồ sơ đã chốt",
  productName: "Tên hàng hóa",
  listingId: "Mã nguồn hàng",
  productId: "Mã sản phẩm",
  categoryId: "Mã danh mục",
  categoryName: "Danh mục",
  unitOfMeasure: "Đơn vị",
  cropYear: "Niên vụ",
  harvestSeason: "Mùa thu hoạch",
  originSnapshot: "Nguồn gốc",
  regionText: "Khu vực",
  plotRefs: "Thửa đất",
  registryEntryId: "Mã đăng ký",
  householdLabel: "Hộ sản xuất",
  geometryType: "Loại hình học",
  geometryHash: "Hash hình học",
  verificationLevel: "Mức xác minh",
  traceabilitySnapshot: "Truy xuất nguồn gốc",
  evidencePackageId: "Mã bộ chứng cứ",
  packageHash: "Hash bộ chứng cứ",
  contractTemplateCode: "Mã mẫu hợp đồng",
  contractTemplateVersion: "Phiên bản mẫu",
  contractTemplateHash: "Hash mẫu",
  coffeeQualityProfileVersion: "Phiên bản hồ sơ chất lượng",
}

const values: Record<string, string> = {
  COFFEE: "Cà phê",
  COFFEE_SALE: "Mua bán cà phê",
  VND: "VND",
  KG: "kg",
  ARABICA: "Arabica",
  ROBUSTA: "Robusta",
  BUYER: "Bên mua",
  SELLER: "Bên bán",
  SHARED: "Hai bên chia sẻ",
  MAXIMUM: "Tối đa",
  MINIMUM: "Tối thiểu",
  SELLER_DELIVERS: "Bên bán giao hàng",
  BUYER_COLLECTS: "Bên mua nhận tại nguồn",
  SELLER_DISPATCH: "Khi bên bán xuất hàng",
  BUYER_RECEIPT: "Khi bên mua nhận hàng",
  BUYER_ACCEPTANCE: "Khi bên mua chấp nhận",
  FULL_PAYMENT: "Khi thanh toán đủ",
  NONE_UNLESS_DISPUTED: "Chỉ kiểm định khi có tranh chấp",
  MANDATORY_BEFORE_SETTLEMENT: "Bắt buộc trước tất toán",
  LEVEL_1_5: "Cấp 1.5",
  LEVEL_2: "Cấp 2",
  LOSER_PAYS: "Bên có lỗi chịu phí",
  BOTH_ACCEPT: "Hai bên chấp thuận",
  BEFORE_FUNDING_REQUEST: "Trước yêu cầu khoá tiền",
  VN_COMMERCIAL_LAW: "Luật Thương mại Việt Nam",
  VN_CIVIL_LAW: "Pháp luật dân sự Việt Nam",
  COMMERCIAL_CUMULATIVE_IF_PROVEN: "Bồi thường thiệt hại khi chứng minh được",
  CIVIL_PENALTY_ONLY_UNLESS_EXPRESSLY_CUMULATIVE:
    "Phạt theo thỏa thuận; bồi thường khi có thỏa thuận cộng dồn",
  EXPRESS_PENALTY_ONLY: "Chỉ áp dụng phạt theo thỏa thuận",
  SELF_DECLARED: "Tự khai báo",
  CADASTRAL_BACKED: "Có hồ sơ địa chính",
  POINT: "Điểm",
  POLYGON: "Đa giác",
}

function asRecord(value: unknown): Fields | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Fields)
    : null
}

function formatText(value: unknown): string {
  if (value == null || value === "") return "—"
  if (typeof value === "boolean") return value ? "Có" : "Không"
  const raw = String(value)
  return values[raw] ?? raw
}

function formatRate(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  const pct = num <= 1 ? num * 100 : num
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(pct)}%`
}

function formatPercentDirect(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(num)}%`
}

function formatDays(value: unknown, business = false): string {
  if (value == null || value === "") return "—"
  return `${String(value)} ${business ? "ngày làm việc" : "ngày"}`
}

function formatMoneyNode(value: unknown, suffix?: string): ReactNode {
  const money = decimalMoney(value)
  if (money === null) return "—"
  return (
    <span className="inline-flex items-baseline gap-1">
      <MoneyDisplay className="text-meta" amount={money} />
      {suffix ? <span className="text-caption text-text-secondary">{suffix}</span> : null}
    </span>
  )
}

function formatNumberKg(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  return `${new Intl.NumberFormat("vi-VN").format(num)} kg`
}

const KNOWN_TOP_LEVEL_KEYS = new Set([
  "agreedPrice",
  "totalContractValue",
  "currency",
  "milestoneSchedule",
  "qualityTerms",
  "deliveryTerms",
  "inspectionTerms",
  "priceBand",
  "priceAdjustmentRule",
  "toleranceRate",
  "shortfallPenaltyThreshold",
  "buyerPenaltyRate",
  "sellerPenaltyRate",
  "forceMajeureReportWindowDays",
  "buyerConfirmWindowDays",
  "fundingLeadBusinessDays",
  "buyerDepositRate",
  "sellerDepositRate",
  "disputeFloorReleaseRate",
  "level2InspectorOrg",
  "legalProfile",
  "goodsTerms",
  "originSnapshot",
  "traceabilitySnapshot",
  "contractTemplateCode",
  "contractTemplateVersion",
  "contractTemplateHash",
  "coffeeQualityProfileVersion",
])

export function ContractTerms({ contract }: { contract: Contract }) {
  const t = contract.terms
  const goods = asRecord(t.goodsTerms)
  const priceBand = asRecord(t.priceBand)
  const priceAdj = asRecord(t.priceAdjustmentRule)
  const quality = asRecord(t.qualityTerms)
  const committedSpec = asRecord(quality?.committedSpec)
  const deviationPolicy = asRecord(quality?.deviationPolicy)
  const delivery = asRecord(t.deliveryTerms)
  const inspection = asRecord(t.inspectionTerms)
  const legal = asRecord(t.legalProfile)
  const origin = asRecord(t.originSnapshot)
  const traceability = asRecord(t.traceabilitySnapshot)
  const schedule = Array.isArray(t.milestoneSchedule) ? t.milestoneSchedule : []

  const partyAndValueItems: KeyValueItem[] = [
    { label: "Bên mua", value: contract.buyerName ?? contract.buyerId, wrapValue: true },
    { label: "Bên bán", value: contract.sellerName ?? contract.sellerId, wrapValue: true },
    {
      label: "Hàng hóa",
      value: formatText(goods?.productName ?? contract.productName ?? committedSpec?.type),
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
    { label: "Khối lượng đã giữ", value: formatNumberKg(contract.reservedQuantity) },
    { label: "Đơn giá chốt", value: formatMoneyNode(t.agreedPrice, "/ kg"), tone: "primary" },
    { label: "Tổng giá trị", value: formatMoneyNode(t.totalContractValue), tone: "primary" },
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
    { label: "Tỷ lệ cọc bên mua", value: formatRate(t.buyerDepositRate), tone: "locked" },
    { label: "Tỷ lệ cọc bên bán", value: formatRate(t.sellerDepositRate), tone: "locked" },
    { label: "Tỷ lệ phạt bên mua", value: formatRate(t.buyerPenaltyRate) },
    { label: "Tỷ lệ phạt bên bán", value: formatRate(t.sellerPenaltyRate) },
    { label: "Tỷ lệ giải ngân sàn", value: formatRate(t.disputeFloorReleaseRate) },
    { label: "Dung sai khối lượng", value: formatRate(t.toleranceRate) },
    { label: "Ngưỡng phạt thiếu hụt", value: formatRate(t.shortfallPenaltyThreshold) },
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

  const qualityMetrics = [
    { key: "moisturePercent", label: "Độ ẩm" },
    { key: "foreignMatterPercent", label: "Tạp chất" },
    { key: "blackBrokenBeansPercent", label: "Hạt đen vỡ" },
  ]

  const deliveryItems: KeyValueItem[] = delivery
    ? Object.entries(delivery).map(([k, v]) => ({
        label: labels[k] ?? k,
        value: formatText(v),
      }))
    : []

  const inspectionItems: KeyValueItem[] = inspection
    ? Object.entries(inspection).map(([k, v]) => ({
        label: labels[k] ?? k,
        value:
          k === "reportDueBusinessDays"
            ? formatDays(v, true)
            : formatText(v),
      }))
    : []

  const legalItems: KeyValueItem[] = legal
    ? Object.entries(legal).map(([k, v]) => ({
        label: labels[k] ?? k,
        value:
          k === "maxContractualPenaltyRate"
            ? formatRate(v)
            : formatText(v),
        wrapValue: true,
      }))
    : []

  const technicalItems: KeyValueItem[] = [
    { label: "Mã nguồn hàng", value: contract.listingId, wrapValue: true },
    ...(t.contractTemplateCode
      ? [
          {
            label: "Mẫu hợp đồng",
            value: `${String(t.contractTemplateCode)} (v${String(t.contractTemplateVersion ?? "—")})`,
          },
        ]
      : []),
    ...(t.coffeeQualityProfileVersion
      ? [
          {
            label: "Hồ sơ chất lượng",
            value: `v${String(t.coffeeQualityProfileVersion)}`,
          },
        ]
      : []),
    ...(origin?.regionText
      ? [{ label: "Vùng trồng", value: formatText(origin.regionText), wrapValue: true }]
      : []),
    ...(traceability?.evidencePackageId
      ? [
          {
            label: "Mã bộ chứng cứ gốc",
            value: String(traceability.evidencePackageId),
            wrapValue: true,
          },
        ]
      : []),
    ...(t.contractTemplateHash
      ? [
          {
            label: "Hash mẫu hợp đồng",
            value: String(t.contractTemplateHash),
            wrapValue: true,
          },
        ]
      : []),
  ]

  const extraKeys = Object.entries(t).filter(
    ([key]) => !KNOWN_TOP_LEVEL_KEYS.has(key)
  )

  return (
    <section className="space-y-6" aria-label="Điều khoản hợp đồng">
      {/* 1. PARTIES & COMMERCIAL SUMMARY */}
      <div className="space-y-3">
        <h2 className="text-h2 font-bold text-text-primary">
          Các bên &amp; giá trị hợp đồng
        </h2>
        <KeyValueList items={partyAndValueItems} />
      </div>

      {/* 2. DELIVERY SCHEDULE TABLE */}
      {schedule.length > 0 ? (
        <div className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Lịch giao hàng cam kết ({schedule.length} đợt)
          </h2>
          <div className="overflow-x-auto rounded-lg border border-border bg-surface">
            <table className="w-full border-collapse text-left text-meta">
              <thead>
                <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
                  <th className="px-4 py-3 font-semibold">Đợt</th>
                  <th className="px-4 py-3 font-semibold">Khối lượng</th>
                  <th className="px-4 py-3 font-semibold">Ngày giao dự kiến</th>
                  <th className="px-4 py-3 font-semibold">Gia hạn</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border-soft">
                {schedule.map((raw, idx) => {
                  const row = asRecord(raw)
                  return (
                    <tr key={String(row?.milestoneIndex ?? idx)}>
                      <td className="px-4 py-3 font-semibold text-text-primary">
                        Đợt {String(row?.milestoneIndex ?? idx + 1)}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-text-primary">
                        {formatNumberKg(row?.committedQuantity)}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-text-secondary">
                        {typeof row?.expectedDeliveryDate === "string"
                          ? vietnamTime(row.expectedDeliveryDate)
                          : "—"}
                      </td>
                      <td className="px-4 py-3 text-text-secondary">
                        {formatDays(row?.graceDays, true)}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </div>
      ) : null}

      {/* 3. QUALITY STANDARDS TABLE */}
      {committedSpec || deviationPolicy ? (
        <div className="space-y-3">
          <h2 className="text-h2 font-bold text-text-primary">
            Tiêu chuẩn chất lượng &amp; sai lệch
          </h2>
          <div className="overflow-x-auto rounded-lg border border-border bg-surface">
            <table className="w-full border-collapse text-left text-meta">
              <thead>
                <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
                  <th className="px-4 py-3 font-semibold">Chỉ tiêu</th>
                  <th className="px-4 py-3 font-semibold">Cam kết</th>
                  <th className="px-4 py-3 font-semibold">Dung sai</th>
                  <th className="px-4 py-3 font-semibold">Ngưỡng phạt</th>
                  <th className="px-4 py-3 font-semibold">Từ chối</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border-soft">
                {qualityMetrics.map(({ key, label }) => {
                  const dev = asRecord(deviationPolicy?.[key])
                  return (
                    <tr key={key}>
                      <td className="px-4 py-3 font-semibold text-text-primary">
                        {label}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-primary font-semibold">
                        {formatPercentDirect(committedSpec?.[key])}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-text-secondary">
                        {formatPercentDirect(dev?.tolerance)}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-text-secondary">
                        {formatPercentDirect(dev?.penalty)}
                      </td>
                      <td className="px-4 py-3 tabular-nums text-danger">
                        {formatPercentDirect(dev?.reject)}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </div>
      ) : null}

      {/* 4. ESCROW, PENALTIES & DEADLINES (2-COL) */}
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

      {/* 5. DELIVERY, INSPECTION & LEGAL (3-COL) */}
      {deliveryItems.length > 0 ||
      inspectionItems.length > 0 ||
      legalItems.length > 0 ? (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {deliveryItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Giao nhận</h2>
              <KeyValueList className="flex-1" layout="stacked" items={deliveryItems} />
            </div>
          ) : null}
          {inspectionItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Kiểm định</h2>
              <KeyValueList className="flex-1" layout="stacked" items={inspectionItems} />
            </div>
          ) : null}
          {legalItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Pháp lý</h2>
              <KeyValueList className="flex-1" layout="stacked" items={legalItems} />
            </div>
          ) : null}
        </div>
      ) : null}

      {/* 6. COLLAPSIBLE TECHNICAL & TRACEABILITY METADATA */}
      <details className="rounded-lg border border-border bg-surface p-5">
        <summary className="cursor-pointer text-meta font-semibold text-text-primary">
          Thông số kỹ thuật, mẫu hợp đồng &amp; truy xuất nguồn gốc
        </summary>
        <div className="mt-4 space-y-4">
          <KeyValueList layout="stacked" items={technicalItems} />
          {extraKeys.length > 0 ? (
            <KeyValueList
              layout="stacked"
              items={extraKeys.map(([key, value]) => ({
                label: labels[key] ?? key,
                value:
                  typeof value === "object"
                    ? JSON.stringify(value)
                    : formatText(value),
              }))}
            />
          ) : null}
        </div>
      </details>
    </section>
  )
}
