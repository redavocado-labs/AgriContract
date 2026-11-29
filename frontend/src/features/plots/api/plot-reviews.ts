import { z } from "zod"
import { apiClient } from "@/shared/api/client"

/** UC12 Operator review of plots (supplementary-services-api.yaml listPlotReviews, getPlotReview, decidePlotReview). */

export const plotReviewStatuses = ["OPEN", "NEEDS_EVIDENCE", "ACCEPTED", "RISK_CONFIRMED"] as const
export const plotReviewReasons = ["OVERLAP", "DUPLICATE", "FOREST_RISK", "PROVINCE_MISMATCH"] as const
export const plotReviewDecisions = ["ACCEPT", "CONFIRM_RISK", "REQUEST_EVIDENCE"] as const
export const PLOT_REVIEW_NOTE_MAX = 1000

const status = z.enum(plotReviewStatuses)
const reason = z.enum(plotReviewReasons)
const percent = z.number().min(0).max(100)

const geometry = z.union([
  z.object({ type: z.literal("Point"), coordinates: z.tuple([z.number(), z.number()]) }),
  z.object({
    type: z.literal("Polygon"),
    coordinates: z.array(z.array(z.tuple([z.number(), z.number()]))).min(1),
  }),
])
export type PlotGeoJson = z.infer<typeof geometry>

const plotGeometryView = z.object({
  registryEntryId: z.string().min(1),
  sellerId: z.string().min(1),
  householdLabel: z.string(),
  geometryType: z.enum(["POINT", "POLYGON"]),
  geometry,
  areaHectares: z.number().nonnegative().nullable(),
})
export type PlotGeometryView = z.infer<typeof plotGeometryView>

export const plotReviewItemSchema = z.object({
  reviewId: z.string().min(1),
  registryEntryId: z.string().min(1),
  sellerId: z.string().min(1),
  householdLabel: z.string(),
  status,
  reasons: z.array(reason).min(1),
  overlapPercent: percent.nullable(),
  openedAt: z.string(),
})
export type PlotReviewItem = z.infer<typeof plotReviewItemSchema>

const plotReviewPageSchema = z.object({
  content: z.array(plotReviewItemSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type PlotReviewPage = z.infer<typeof plotReviewPageSchema>

export const plotReviewDetailSchema = plotReviewItemSchema.extend({
  plot: plotGeometryView,
  overlappingPlots: z.array(plotGeometryView.extend({ overlapPercent: percent })),
  geoRiskLevel: z.enum(["LOW_RISK", "HIGH_RISK", "INCONCLUSIVE"]).nullable(),
  verificationLevel: z.enum(["SELF_DECLARED", "CADASTRAL_BACKED"]),
  cadastralExtractFileId: z.string().nullable(),
  fieldPhotoVerifiedAt: z.string().nullable(),
  history: z.array(z.object({
    decision: z.enum(plotReviewDecisions),
    note: z.string(),
    operatorId: z.string(),
    decidedAt: z.string(),
  })),
})
export type PlotReviewDetail = z.infer<typeof plotReviewDetailSchema>
export type PlotReviewStatus = z.infer<typeof status>
export type PlotReviewReason = z.infer<typeof reason>
export type PlotReviewDecision = (typeof plotReviewDecisions)[number]

function sameReview(detail: PlotReviewDetail, reviewId: string) {
  if (detail.reviewId.toLowerCase() !== reviewId.toLowerCase())
    throw new Error("Hồ sơ review trả về không khớp.")
  return detail
}

export async function listPlotReviews(
  statuses: readonly PlotReviewStatus[],
  page: number,
  signal?: AbortSignal
) {
  const { data } = await apiClient.get<unknown>("/api/v1/admin/plot-reviews", {
    params: { status: statuses.join(","), page, size: 20 },
    signal,
  })
  return plotReviewPageSchema.parse(data)
}

export async function getPlotReview(reviewId: string, signal?: AbortSignal) {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/admin/plot-reviews/${encodeURIComponent(reviewId)}`,
    { signal }
  )
  return sameReview(plotReviewDetailSchema.parse(data), reviewId)
}

/** The same key for a retry of the same decision returns the stored result (decidePlotReview). */
export async function decidePlotReview(
  reviewId: string,
  decision: PlotReviewDecision,
  note: string,
  key: string
) {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/plot-reviews/${encodeURIComponent(reviewId)}/decision`,
    { decision, note },
    { headers: { "Idempotency-Key": key } }
  )
  return sameReview(plotReviewDetailSchema.parse(data), reviewId)
}
