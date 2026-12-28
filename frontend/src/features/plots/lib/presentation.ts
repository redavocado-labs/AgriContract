import type {
  PlotReviewDecision,
  PlotReviewReason,
  PlotReviewStatus,
} from "../api/plot-reviews"

export const plotReviewStatusLabel: Record<PlotReviewStatus, string> = {
  OPEN: "Chờ xem xét",
  NEEDS_EVIDENCE: "Chờ bên bán bổ sung",
  ACCEPTED: "Đã chấp nhận",
  RISK_CONFIRMED: "Đã xác nhận rủi ro",
}

export const plotReviewStatusVariant: Record<PlotReviewStatus, "warning" | "info" | "success" | "danger"> = {
  OPEN: "warning",
  NEEDS_EVIDENCE: "info",
  ACCEPTED: "success",
  RISK_CONFIRMED: "danger",
}

export const plotReviewReasonLabel: Record<PlotReviewReason, string> = {
  OVERLAP: "Trùng lô với người bán khác",
  DUPLICATE: "Khai trùng hình lô",
  FOREST_RISK: "Rủi ro rừng",
  PROVINCE_MISMATCH: "Toạ độ không nằm trong tỉnh đã khai",
}

export const plotReviewDecisionLabel: Record<PlotReviewDecision, string> = {
  ACCEPT: "Chấp nhận",
  CONFIRM_RISK: "Xác nhận rủi ro",
  REQUEST_EVIDENCE: "Yêu cầu bổ sung bằng chứng",
}

export const geoRiskLabel = {
  LOW_RISK: "Rủi ro rừng thấp",
  HIGH_RISK: "Rủi ro rừng cao",
  INCONCLUSIVE: "Chưa kết luận được",
} as const

export const verificationLevelLabel = {
  SELF_DECLARED: "Tự khai báo",
  CADASTRAL_BACKED: "Có trích lục địa chính",
} as const

export function formatPercent(value: number | null) {
  return value === null ? "—" : `${value.toLocaleString("vi-VN", { maximumFractionDigits: 2 })} %`
}

export function formatHectares(value: number | null) {
  return value === null ? "—" : `${value.toLocaleString("vi-VN", { maximumFractionDigits: 4 })} ha`
}
