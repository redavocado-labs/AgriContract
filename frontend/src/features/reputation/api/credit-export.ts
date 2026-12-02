import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const creditExportSchema = z.object({
  organizationId: z.string().uuid(),
  organizationName: z.string().optional(),
  generatedAt: z.string(),
  paymentHistory: z.object({
    settledMilestones: z.number().int().min(0),
    onTimeMilestones: z.number().int().min(0),
  }),
  tradingVolume: z.object({
    settledContracts: z.number().int().min(0),
    settledQuantityKg: z.number().min(0),
    settledAmount: z.string().regex(/^[0-9]+\.[0-9]{2}$/),
  }),
  breaches: z.object({
    attributedBreaches: z.number().int().min(0),
    locks: z.number().int().min(0),
  }),
  tenure: z.object({
    firstContractDate: z.string().nullable(),
    activeMonthsSpan: z.number().int().min(0),
  }),
  distinctCounterparties: z.number().int().min(0),
  disclaimer: z.string().optional(),
})

export type CreditExport = z.infer<typeof creditExportSchema>

export async function getMyCreditExport(
  signal?: AbortSignal
): Promise<CreditExport> {
  const response = await apiClient.get("/api/v1/reputation/me/credit-export", {
    signal,
  })
  return creditExportSchema.parse(response.data)
}

export function creditExportErrorMessage(failure: unknown): string {
  const { status, code } = parseApiError(failure)
  if (code === "COUNTERPARTY_DIVERSITY_NOT_MET" || status === 409) {
    return "Chưa đủ số lượng đối tác độc lập từ các hợp đồng đã hoàn tất để xuất bản xác nhận uy tín giao dịch."
  }
  if (status === 403) {
    return "Chỉ người đại diện pháp luật hoặc thành viên có quyền quản trị tổ chức mới được xuất bản xác nhận này."
  }
  return "Không thể tạo bản xác nhận uy tín giao dịch lúc này. Vui lòng thử lại."
}
