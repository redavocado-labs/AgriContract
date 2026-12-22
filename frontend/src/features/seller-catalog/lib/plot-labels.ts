import {
  plotReviewStatusLabel,
  plotReviewStatusVariant,
  verificationLevelLabel,
  type PlotRowLabel,
} from "@/features/plots"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { PlotRegistryItem } from "../api/catalog"

/** UC10 latest cadastral extract upload; MSG23 while scanning, MSG24 when the scan failed (SRS message list). */
export const cadastralExtractStatusMeta = {
  PENDING_SCAN: {
    label: "Trích lục đang kiểm tra",
    variant: "info",
    message: "Tệp đang được kiểm tra. Bạn có thể dùng tệp khi kiểm tra xong.",
  },
  ACCEPTED: {
    label: "Trích lục đã qua kiểm tra",
    variant: "success",
    message: "Trích lục địa chính đã qua kiểm tra bảo mật.",
  },
  REJECTED: {
    label: "Trích lục bị từ chối",
    variant: "danger",
    message:
      "Tệp không qua kiểm tra bảo mật và không dùng được. Vui lòng tải lên tệp khác.",
  },
} as const satisfies Record<
  NonNullable<PlotRegistryItem["cadastralExtractStatus"]>,
  PlotRowLabel & { message: string }
>

/** A field photo is accepted only on a plot whose forest-risk label is HIGH_RISK or INCONCLUSIVE (UC11). */
export function canSubmitFieldPhoto(plot: PlotRegistryItem): boolean {
  return plot.geoRiskLevel === "HIGH_RISK" || plot.geoRiskLevel === "INCONCLUSIVE"
}

/** An OPEN or NEEDS_EVIDENCE review locks the shape: update and delete answer 409 PLOT_UNDER_REVIEW (D111). */
export function hasOpenReview(plot: PlotRegistryItem): boolean {
  return plot.review?.status === "OPEN" || plot.review?.status === "NEEDS_EVIDENCE"
}

export function fieldPhotoLabel(plot: PlotRegistryItem): string | null {
  return plot.fieldPhotoVerifiedAt
    ? `Đã xác minh bằng ảnh tại vườn ${vietnamTime(plot.fieldPhotoVerifiedAt)}`
    : null
}

/** Labels of "Lô đất của tôi" next to the forest-risk badge (issue 765). */
export function plotStatusLabels(plot: PlotRegistryItem): PlotRowLabel[] {
  const labels: PlotRowLabel[] = [
    {
      label: verificationLevelLabel[plot.verificationLevel],
      variant: plot.verificationLevel === "CADASTRAL_BACKED" ? "success" : "neutral",
    },
  ]
  if (plot.cadastralExtractStatus) {
    const meta = cadastralExtractStatusMeta[plot.cadastralExtractStatus]
    labels.push({ label: meta.label, variant: meta.variant })
  }
  if (plot.fieldPhotoVerifiedAt) {
    labels.push({ label: "Đã xác minh bằng ảnh tại vườn", variant: "success" })
  }
  if (plot.review) {
    labels.push({
      label: `Xem xét: ${plotReviewStatusLabel[plot.review.status]}`,
      variant: plotReviewStatusVariant[plot.review.status],
    })
  }
  return labels
}
