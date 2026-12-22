import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

/** UC53 reports (supplementary-services-api.yaml /api/v1/analytics/*, D103). Money is a two-decimal string. */
const money = z.string().regex(/^-?\d+\.\d{2}$/)
const rate = z.number().min(0).nullable()
const month = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/)

export const terminationReportSchema = z.object({
  year: z.number().int(),
  withdrawnOffers: z.number().int().min(0),
  data: z.array(
    z.object({
      commodity: z.string(),
      totalSettled: z.number().int().min(0),
      sellerBreaches: z.number().int().min(0),
      buyerBreaches: z.number().int().min(0),
      mutualExits: z.number().int().min(0),
      noFaultExits: z.number().int().min(0),
      sellerBreachRate: rate,
      buyerBreachRate: rate,
    })
  ),
})
export type TerminationReport = z.infer<typeof terminationReportSchema>

export const escrowEffectivenessSchema = z.object({
  month,
  metrics: z.object({
    milestoneCount: z.number().int().min(0),
    totalLockedVolume: money,
    totalActualDisbursed: money,
    totalShortfallDelta: money,
    escrowEfficiencyRate: rate,
    forceMajeureImpact: money,
  }),
})
export type EscrowEffectivenessReport = z.infer<typeof escrowEffectivenessSchema>

export const forceMajeureTrendSchema = z.object({
  year: z.number().int(),
  totalIncidents: z.number().int().min(0),
  byCommodity: z.record(z.string(), z.number().int().min(1)),
  byMonth: z.array(z.object({ month, incidents: z.number().int().min(1) })),
  peakMonths: z.array(z.string()),
})
export type ForceMajeureTrendReport = z.infer<typeof forceMajeureTrendSchema>

export async function getTerminationReport(year: number, signal?: AbortSignal): Promise<TerminationReport> {
  const { data } = await apiClient.get("/api/v1/analytics/terminations", { params: { year }, signal })
  return terminationReportSchema.parse(data)
}

export async function getEscrowEffectiveness(monthValue: string, signal?: AbortSignal): Promise<EscrowEffectivenessReport> {
  const { data } = await apiClient.get("/api/v1/analytics/escrow-effectiveness", { params: { month: monthValue }, signal })
  return escrowEffectivenessSchema.parse(data)
}

export async function getForceMajeureTrends(year: number, signal?: AbortSignal): Promise<ForceMajeureTrendReport> {
  const { data } = await apiClient.get("/api/v1/analytics/force-majeure-trends", { params: { year }, signal })
  return forceMajeureTrendSchema.parse(data)
}

export function analyticsError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.status === 400) return "Năm hoặc tháng không hợp lệ."
  if (parsed.status === 403) return "Chỉ Quản trị viên được xem báo cáo phân tích."
  if (parsed.status === 401) return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 503) return "Dịch vụ báo cáo đang khởi động. Vui lòng thử lại sau ít phút."
  return parsed.message || "Không tải được báo cáo từ máy chủ."
}
