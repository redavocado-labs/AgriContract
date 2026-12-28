import type { TimelineNode } from "@/shared/ui/milestone-timeline"
import type {
  Milestone,
  MilestoneStatus,
} from "@/features/contracts"
import type { MilestoneDetail, SettlementPath } from "../api/milestones"
import { displayKg } from "./milestone-consent"
import { vietnamTime } from "@/shared/lib/vietnam-time"

type BadgeVariant =
  "primary" | "success" | "warning" | "danger" | "info" | "neutral"

export const milestoneStatusLabel: Record<MilestoneStatus, string> = {
  CREATED: "Chờ khoá tiền đợt",
  IN_PROGRESS: "Đang chuẩn bị hàng",
  SELLER_WEIGHED: "Đã cân, đang vận chuyển",
  BUYER_RECEIVED: "Đã nhận, chờ xác nhận",
  AWAITING_SELLER_RESPONSE: "Chờ bên bán phản hồi",
  CONTESTED: "Đang tranh chấp",
  FORCE_MAJEURE_PENDING_REVIEW: "Chờ xét bất khả kháng",
  SETTLED: "Đã tất toán",
}

export const milestoneStatusVariant: Record<MilestoneStatus, BadgeVariant> = {
  CREATED: "neutral",
  IN_PROGRESS: "info",
  SELLER_WEIGHED: "info",
  BUYER_RECEIVED: "warning",
  AWAITING_SELLER_RESPONSE: "warning",
  CONTESTED: "danger",
  FORCE_MAJEURE_PENDING_REVIEW: "warning",
  SETTLED: "success",
}

export const fundingLabel: Record<Milestone["fundingStatus"], string> = {
  NOT_REQUESTED: "Chưa tới ngày khoá tiền",
  FUNDING_PENDING: "Đang khoá tiền đợt",
  LOCKED: "Đã khoá tiền đợt",
  FUNDING_FAILED: "Khoá tiền đợt thất bại",
}

const fundingFailureReasonLabels: Record<string, string> = {
  INSUFFICIENT_BALANCE: "Tài khoản bên mua không đủ số dư",
  BANK_UNAVAILABLE: "Kết nối ngân hàng đang gián đoạn",
  SYSTEM_LOCK_ACTIVE: "Hệ thống thanh toán đang tạm khoá an toàn",
}

export function fundingFailureReasonLabel(reason: string | null | undefined) {
  if (!reason) return "Chưa rõ nguyên nhân từ ngân hàng"
  return fundingFailureReasonLabels[reason] ?? "Lỗi chưa phân loại"
}

export const settlementPathLabel: Record<SettlementPath, string> = {
  CLEAN_CONFIRMED: "Bên mua xác nhận đúng",
  CLEAN_AUTO_CONFIRMED: "Tự xác nhận khi hết hạn",
  SELLER_SILENT_QUANTITY: "Bên bán không phản hồi báo thiếu cân",
  INSPECTION_RESOLVED: "Theo kết quả giám định",
  CONCEDED: "Một bên chấp nhận yêu cầu của bên kia",
  MUTUAL_SETTLEMENT: "Hai bên thoả thuận",
  FORCE_MAJEURE: "Bất khả kháng, không còn hàng để giao",
  BREACH_DECISION: "Tất toán theo kết luận vi phạm giao nhận",
}

export const issueTypeLabel = {
  QUANTITY: "Thiếu khối lượng",
  QUALITY: "Sai chất lượng",
} as const

const kg = (value: number) => `${displayKg(value)} kg`
const shortTime = (value?: string | null) =>
  value ? vietnamTime(value).replace(" (giờ Việt Nam)", "") : ""

/**
 * Timeline nodes of the existing MilestoneTimeline. The dispute branch
 * (AWAITING_SELLER_RESPONSE -> CONTESTED) is shown only once a flag exists.
 */
export function milestoneTimeline(detail: MilestoneDetail): TimelineNode[] {
  const {
    milestone: m,
    sellerDeclaration,
    buyerReceipt,
    flag,
    settlement,
  } = detail
  const order: MilestoneStatus[] = flag
    ? [
        "CREATED",
        "IN_PROGRESS",
        "SELLER_WEIGHED",
        "BUYER_RECEIVED",
        "AWAITING_SELLER_RESPONSE",
        "CONTESTED",
        "SETTLED",
      ]
    : ["CREATED", "IN_PROGRESS", "SELLER_WEIGHED", "BUYER_RECEIVED", "SETTLED"]
  const current =
    m.status === "FORCE_MAJEURE_PENDING_REVIEW"
      ? order.indexOf(
          sellerDeclaration
            ? "SELLER_WEIGHED"
            : m.fundingStatus === "LOCKED"
              ? "IN_PROGRESS"
              : "CREATED"
        )
      : order.indexOf(m.status)
  const meta: Partial<Record<MilestoneStatus, string>> = {
    CREATED: `Khoá tiền dự kiến ${vietnamTime(m.fundingScheduledDate)}`,
    IN_PROGRESS: `Hạn giao ${vietnamTime(m.effectiveDeliveryDeadline)}`,
    SELLER_WEIGHED: sellerDeclaration
      ? `${kg(sellerDeclaration.sellerDeclaredWeight)} · ${shortTime(sellerDeclaration.declaredAt)}`
      : "Bên bán cân trước khi xe chạy",
    BUYER_RECEIVED: buyerReceipt
      ? `${kg(buyerReceipt.buyerReceivedWeight)} · ${shortTime(buyerReceipt.receivedAt)}`
      : "Bên mua cân lại khi nhận",
    AWAITING_SELLER_RESPONSE: flag
      ? `${issueTypeLabel[flag.issueType]} · ${shortTime(flag.flaggedAt)}`
      : "",
    CONTESTED: flag?.contestedAt
      ? `Giám định cấp 1.5 · ${shortTime(flag.contestedAt)}`
      : "Giám định cấp 1.5 nếu bên bán phản đối",
    SETTLED: settlement
      ? `${settlementPathLabel[settlement.path]} · ${shortTime(settlement.settledAt)}`
      : "Giải ngân và hoàn tiền theo kết quả",
  }
  return order.map((status, index) => ({
    key: status,
    title: milestoneStatusLabel[status],
    meta: meta[status] ?? "",
    status:
      m.status === "SETTLED" || index < current
        ? "done"
        : index === current
          ? "active"
          : "upcoming",
  }))
}

/** Whole days left before a server deadline (rounded down); display only. */
export function daysLeft(deadline: string, now = Date.now()) {
  return Math.floor((Date.parse(deadline) - now) / 86_400_000)
}
export function secondsLeft(deadline: string, now = Date.now()) {
  return Math.max(0, Math.floor((Date.parse(deadline) - now) / 1000))
}
/** A date-only deadline (YYYY-MM-DD) expires at 23:59:59.999 Asia/Ho_Chi_Minh. */
export function isVietnamDayPassed(dateYmd: string, now = Date.now()) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateYmd)) return false
  return now > Date.parse(`${dateYmd}T23:59:59.999+07:00`)
}

/** Today's YYYY-MM-DD in Asia/Ho_Chi_Minh (UTC+7). */
export function vietnamTodayYmd(now = Date.now()): string {
  return new Date(now + 7 * 3_600_000).toISOString().slice(0, 10)
}

/** Adds N Vietnam business days (Mon-Fri) to a YYYY-MM-DD anchor (fallback when server deadline omitted in mock). */
export function addVietnamBusinessDays(dateYmd: string, days: number): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateYmd) || days <= 0) return dateYmd
  let cur = new Date(`${dateYmd}T12:00:00Z`)
  let left = days
  while (left > 0) {
    cur = new Date(cur.getTime() + 86_400_000)
    const dow = cur.getUTCDay()
    if (dow !== 0 && dow !== 6) left -= 1
  }
  return cur.toISOString().slice(0, 10)
}

export const breachStatusLabel = {
  REPORTED: "Mới nhận",
  UNDER_REVIEW: "Đang xem xét",
  RESOLVED: "Đã duyệt",
} as const

export const breachStatusVariant = {
  REPORTED: "warning",
  UNDER_REVIEW: "info",
  RESOLVED: "success",
} as const satisfies Record<keyof typeof breachStatusLabel, BadgeVariant>

export function canReadMilestoneCase(roles: readonly string[]) {
  return roles.some(
    (role) => role === "BUYER" || role === "SELLER" || role === "ARBITRATOR"
  )
}
