import { z } from "zod"
import type { Contract, Fields } from "../types/contract"

const price = z
  .string()
  .regex(
    /^\d{1,8}\.\d{2}$/,
    "Nhập VND/kg với đúng 2 chữ số thập phân (vd 95000.00)."
  )
const percent = (min: number, max: number) =>
  z.coerce
    .number({ error: "Nhập một số." })
    .min(min, `Tối thiểu ${min}%.`)
    .max(max, `Tối đa ${max}%.`)
const days = (min: number, max: number) =>
  z.coerce
    .number({ error: "Nhập số ngày." })
    .int("Nhập số nguyên.")
    .min(min, `Tối thiểu ${min} ngày.`)
    .max(max, `Tối đa ${max} ngày.`)

export const offerSchema = z
  .object({
    agreedPrice: price,
    minimumUnitPrice: price,
    maximumUnitPrice: price,
    milestones: z
      .array(
        z.object({
          committedQuantity: z.coerce
            .number({ error: "Nhập khối lượng." })
            .positive("Khối lượng phải lớn hơn 0.")
            .max(1_000_000, "Tối đa 1.000.000 kg mỗi đợt."),
          expectedDeliveryDate: z
            .string()
            .regex(/^\d{4}-\d{2}-\d{2}$/, "Chọn ngày giao."),
          graceDays: days(0, 30),
        })
      )
      .min(1, "Cần ít nhất một đợt giao.")
      .max(100),
    coffeeType: z.enum(["ARABICA", "ROBUSTA"]),
    moisturePercent: percent(0, 100),
    foreignMatterPercent: percent(0, 100),
    blackBrokenBeansPercent: percent(0, 100),
    toleranceRate: percent(0, 10),
    shortfallPenaltyThreshold: percent(3, 15),
    buyerPenaltyRate: percent(0, 8),
    sellerPenaltyRate: percent(0, 8),
    buyerDepositRate: percent(3, 10),
    sellerDepositRate: percent(0, 100),
    buyerConfirmWindowDays: days(2, 10),
    fundingLeadBusinessDays: days(3, 60),
    offerValidityBusinessDays: days(1, 5),
    inspectionRequirement: z.enum([
      "NONE_UNLESS_DISPUTED",
      "MANDATORY_BEFORE_SETTLEMENT",
    ]),
    level2InspectorOrg: z
      .string()
      .nullable()
      .optional()
      .transform((value) => value?.trim() || null),
  })
  .refine(
    (v) =>
      Number(v.minimumUnitPrice) <= Number(v.agreedPrice) &&
      Number(v.agreedPrice) <= Number(v.maximumUnitPrice),
    { path: ["agreedPrice"], message: "Đơn giá phải nằm trong biên độ giá." }
  )
export type OfferValues = z.input<typeof offerSchema>
export type OfferOutput = z.output<typeof offerSchema>

export const OFFER_SERVER_FIELDS = [
  "agreedPrice",
  "minimumUnitPrice",
  "maximumUnitPrice",
  "milestones",
  "coffeeType",
  "moisturePercent",
  "foreignMatterPercent",
  "blackBrokenBeansPercent",
  "toleranceRate",
  "shortfallPenaltyThreshold",
  "buyerPenaltyRate",
  "sellerPenaltyRate",
  "buyerDepositRate",
  "sellerDepositRate",
  "buyerConfirmWindowDays",
  "fundingLeadBusinessDays",
  "offerValidityBusinessDays",
  "inspectionRequirement",
  "level2InspectorOrg",
] as const satisfies readonly (keyof OfferValues)[]

export const OFFER_SERVER_FIELD_MESSAGES: Partial<
  Record<(typeof OFFER_SERVER_FIELDS)[number], string>
> = {
  agreedPrice: "Đơn giá thoả thuận không hợp lệ hoặc nằm ngoài biên độ giá.",
  minimumUnitPrice: "Giá tối thiểu không hợp lệ.",
  maximumUnitPrice: "Giá tối đa không hợp lệ.",
  milestones: "Lịch và khối lượng các đợt giao chưa hợp lệ.",
  moisturePercent: "Độ ẩm tối đa chưa hợp lệ.",
  foreignMatterPercent: "Tạp chất tối đa chưa hợp lệ.",
  blackBrokenBeansPercent: "Tỷ lệ hạt đen vỡ chưa hợp lệ.",
  toleranceRate: "Dung sai khối lượng chưa hợp lệ.",
  shortfallPenaltyThreshold: "Ngưỡng phạt giao thiếu phải trong phạm vi cho phép.",
  buyerPenaltyRate: "Tỷ lệ phạt bên mua vượt giới hạn cho phép.",
  sellerPenaltyRate: "Tỷ lệ phạt bên bán vượt giới hạn cho phép.",
  buyerDepositRate: "Tỷ lệ cọc bên mua chưa hợp lệ.",
  sellerDepositRate: "Tỷ lệ cọc bên bán chưa hợp lệ.",
  buyerConfirmWindowDays: "Hạn xác nhận nhận hàng chưa hợp lệ.",
  fundingLeadBusinessDays: "Số ngày khoá tiền trước khi giao chưa hợp lệ.",
  offerValidityBusinessDays: "Hạn hiệu lực đề nghị phải từ 1 đến 5 ngày làm việc.",
  level2InspectorOrg: "Đơn vị giám định cấp 2 không nằm trong danh sách cho phép.",
}

const rate = (value: number) => Number((value / 100).toFixed(4))

/**
 * ContractTermsInput from the form. Signed defaults the form does not expose
 * (delivery allocation, deviation policy, legal profile) follow the reference
 * offer in tests/api/contract/06-create-contract.bru; both parties can still
 * review them on the detail page before signing.
 */
export function offerTerms(v: OfferOutput): Fields {
  const deviation = {
    direction: "MAXIMUM",
    tolerance: 0.5,
    penalty: 1,
    reject: 2,
    discountRate: 0.02,
  }
  return {
    agreedPrice: v.agreedPrice,
    currency: "VND",
    milestoneSchedule: v.milestones.map((m, index) => ({
      milestoneIndex: index + 1,
      committedQuantity: m.committedQuantity,
      expectedDeliveryDate: m.expectedDeliveryDate,
      graceDays: m.graceDays,
    })),
    qualityTerms: {
      commodity: "COFFEE",
      committedSpec: {
        commodity: "COFFEE",
        type: v.coffeeType,
        moisturePercent: v.moisturePercent,
        foreignMatterPercent: v.foreignMatterPercent,
        blackBrokenBeansPercent: v.blackBrokenBeansPercent,
      },
      deviationPolicy: {
        type: { rejectOnMismatch: true },
        moisturePercent: deviation,
        foreignMatterPercent: deviation,
        blackBrokenBeansPercent: deviation,
      },
    },
    deliveryTerms: {
      deliveryResponsibility: "SELLER_DELIVERS",
      riskTransferPoint: "BUYER_RECEIPT",
      titleTransferPoint: "FULL_PAYMENT",
      transportCostBearer: "SELLER",
      unloadingCostBearer: "BUYER",
    },
    inspectionTerms: {
      requirement: v.inspectionRequirement,
      requiredTier: "LEVEL_1_5",
      reportDueBusinessDays: 5,
      inspectionCostResponsibility: "LOSER_PAYS",
    },
    priceBand: {
      minimumUnitPrice: v.minimumUnitPrice,
      maximumUnitPrice: v.maximumUnitPrice,
    },
    priceAdjustmentRule: {
      acceptanceMode: "BOTH_ACCEPT",
      cutoff: "BEFORE_FUNDING_REQUEST",
      maximumAcceptedAdjustmentsPerMilestone: 1,
    },
    toleranceRate: rate(v.toleranceRate),
    shortfallPenaltyThreshold: rate(v.shortfallPenaltyThreshold),
    buyerPenaltyRate: rate(v.buyerPenaltyRate),
    sellerPenaltyRate: rate(v.sellerPenaltyRate),
    forceMajeureReportWindowDays: 7,
    buyerConfirmWindowDays: v.buyerConfirmWindowDays,
    fundingLeadBusinessDays: v.fundingLeadBusinessDays,
    buyerDepositRate: rate(v.buyerDepositRate),
    disputeFloorReleaseRate: 0.5,
    sellerDepositRate: rate(v.sellerDepositRate),
    level2InspectorOrg: v.level2InspectorOrg ?? null,
    legalProfile: {
      governingLaw: "VN_COMMERCIAL_LAW",
      contractType: "COFFEE_SALE",
      maxContractualPenaltyRate: 0.08,
      damagesPolicy: "COMMERCIAL_CUMULATIVE_IF_PROVEN",
    },
  }
}

/** Starting values: listing asking price, a ±10% band, declared quality. */
export function offerDefaults(listing: {
  askingUnitPrice: string
  declaredQualitySpec?: {
    type: "ARABICA" | "ROBUSTA"
    moisturePercent: number
    foreignMatterPercent: number
    blackBrokenBeansPercent: number
  } | null
  minOrderQuantity?: number | null
}): OfferValues {
  const asking = Number(listing.askingUnitPrice)
  const band = (factor: number) => Math.round(asking * factor).toFixed(2)
  const spec = listing.declaredQualitySpec
  return {
    agreedPrice: listing.askingUnitPrice,
    minimumUnitPrice: band(0.9),
    maximumUnitPrice: band(1.1),
    milestones: [
      {
        committedQuantity: listing.minOrderQuantity ?? "",
        expectedDeliveryDate: "",
        graceDays: 2,
      },
    ],
    coffeeType: spec?.type ?? "ROBUSTA",
    moisturePercent: spec?.moisturePercent ?? 12.5,
    foreignMatterPercent: spec?.foreignMatterPercent ?? 0.5,
    blackBrokenBeansPercent: spec?.blackBrokenBeansPercent ?? 5,
    toleranceRate: 5,
    shortfallPenaltyThreshold: 5,
    buyerPenaltyRate: 8,
    sellerPenaltyRate: 6,
    buyerDepositRate: 5,
    sellerDepositRate: 3,
    buyerConfirmWindowDays: 3,
    fundingLeadBusinessDays: 7,
    offerValidityBusinessDays: 5,
    inspectionRequirement: "NONE_UNLESS_DISPUTED",
    level2InspectorOrg: "",
  }
}

function asRecord(value: unknown): Record<string, unknown> | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null
}

function formatPrice2(value: unknown, fallback: string): string {
  if (typeof value === "string" && /^\d+(\.\d{1,2})?$/.test(value)) {
    const n = Number(value)
    if (Number.isFinite(n)) return n.toFixed(2)
  }
  if (typeof value === "number" && Number.isFinite(value) && value >= 0) {
    return value.toFixed(2)
  }
  return fallback
}

function asPercent(value: unknown, fallback: number): number {
  return typeof value === "number" && Number.isFinite(value)
    ? Number((value * 100).toFixed(2))
    : fallback
}

function asNum(value: unknown, fallback: number): number {
  return typeof value === "number" && Number.isFinite(value) ? value : fallback
}

/** Pre-fill the replacement offer form from the active contract's terms & milestones. */
export function offerDefaultsFromContract(contract: Contract): OfferValues {
  const terms = contract.terms
  const agreedPrice = formatPrice2(terms.agreedPrice, "95000.00")
  const asking = Number(agreedPrice)
  const priceBand = asRecord(terms.priceBand)
  const band = (factor: number) => Math.round(asking * factor).toFixed(2)
  const qualityTerms = asRecord(terms.qualityTerms)
  const committedSpec = asRecord(qualityTerms?.committedSpec)
  const inspectionTerms = asRecord(terms.inspectionTerms)
  const schedule = Array.isArray(terms.milestoneSchedule)
    ? terms.milestoneSchedule
        .map(asRecord)
        .filter((item): item is Record<string, unknown> => item !== null)
    : []
  const fallbackMilestones = [...contract.milestones]
    .sort((a, b) => a.milestoneIndex - b.milestoneIndex)
    .map((m) => ({
      committedQuantity: m.committedQuantity,
      expectedDeliveryDate: m.expectedDeliveryDate,
      graceDays: m.graceDays,
    }))
  const milestones =
    schedule.length > 0
      ? schedule.map((m, idx) => {
          const fb = fallbackMilestones[idx]
          return {
            committedQuantity: asNum(
              m.committedQuantity,
              fb?.committedQuantity ?? 1000
            ),
            expectedDeliveryDate:
              typeof m.expectedDeliveryDate === "string"
                ? m.expectedDeliveryDate
                : (fb?.expectedDeliveryDate ?? ""),
            graceDays: asNum(m.graceDays, fb?.graceDays ?? 2),
          }
        })
      : fallbackMilestones.length > 0
        ? fallbackMilestones
        : [{ committedQuantity: 1000, expectedDeliveryDate: "", graceDays: 2 }]

  return {
    agreedPrice,
    minimumUnitPrice: formatPrice2(priceBand?.minimumUnitPrice, band(0.9)),
    maximumUnitPrice: formatPrice2(priceBand?.maximumUnitPrice, band(1.1)),
    milestones,
    coffeeType: committedSpec?.type === "ARABICA" ? "ARABICA" : "ROBUSTA",
    moisturePercent: asNum(committedSpec?.moisturePercent, 12.5),
    foreignMatterPercent: asNum(committedSpec?.foreignMatterPercent, 0.5),
    blackBrokenBeansPercent: asNum(committedSpec?.blackBrokenBeansPercent, 5),
    toleranceRate: asPercent(terms.toleranceRate, 5),
    shortfallPenaltyThreshold: asPercent(terms.shortfallPenaltyThreshold, 5),
    buyerPenaltyRate: asPercent(terms.buyerPenaltyRate, 8),
    sellerPenaltyRate: asPercent(terms.sellerPenaltyRate, 6),
    buyerDepositRate: asPercent(terms.buyerDepositRate, 5),
    sellerDepositRate: asPercent(terms.sellerDepositRate, 3),
    buyerConfirmWindowDays: asNum(terms.buyerConfirmWindowDays, 3),
    fundingLeadBusinessDays: asNum(terms.fundingLeadBusinessDays, 7),
    offerValidityBusinessDays: 5,
    inspectionRequirement:
      inspectionTerms?.requirement === "MANDATORY_BEFORE_SETTLEMENT"
        ? "MANDATORY_BEFORE_SETTLEMENT"
        : "NONE_UNLESS_DISPUTED",
    level2InspectorOrg:
      typeof terms.level2InspectorOrg === "string"
        ? terms.level2InspectorOrg
        : "",
  }
}
