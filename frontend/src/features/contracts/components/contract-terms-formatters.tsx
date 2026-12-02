import type { ReactNode } from "react"

import { MoneyDisplay } from "@/shared/ui/money-display"
import type { Fields } from "../types/contract"
import { decimalMoney } from "../types/presentation"

export const TERM_LABELS: Record<string, string> = {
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

const TERM_VALUES: Record<string, string> = {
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

export const KNOWN_TOP_LEVEL_KEYS = new Set([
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

export function asRecord(value: unknown): Fields | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Fields)
    : null
}

export function formatText(value: unknown): string {
  if (value == null || value === "") return "—"
  if (typeof value === "boolean") return value ? "Có" : "Không"
  const raw = String(value)
  return TERM_VALUES[raw] ?? raw
}

export function formatRate(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  const pct = num <= 1 ? num * 100 : num
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(pct)}%`
}

export function formatPercentDirect(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(num)}%`
}

export function formatDays(value: unknown, business = false): string {
  if (value == null || value === "") return "—"
  return `${String(value)} ${business ? "ngày làm việc" : "ngày"}`
}

export function formatMoneyNode(value: unknown, suffix?: string): ReactNode {
  const money = decimalMoney(value)
  if (money === null) return "—"
  return (
    <span className="inline-flex items-baseline gap-1">
      <MoneyDisplay className="text-meta" amount={money} />
      {suffix ? <span className="text-caption text-text-secondary">{suffix}</span> : null}
    </span>
  )
}

export function formatNumberKg(value: unknown): string {
  if (value == null || value === "") return "—"
  const num = Number(value)
  if (!Number.isFinite(num)) return String(value)
  return `${new Intl.NumberFormat("vi-VN").format(num)} kg`
}
