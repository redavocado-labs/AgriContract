import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const storedReportFileSchema = z.object({
  fileId: z.string().min(1),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
})
export type StoredReportFile = z.infer<typeof storedReportFileSchema>

/** InspectorAssignment (issue 749): the signed-in inspector's own Level 1.5 assignments. */
export const inspectorAssignmentSchema = z.object({
  commissionId: z.string().min(1),
  contractId: z.string().min(1),
  milestoneId: z.string().min(1),
  assignedAt: z.string().min(1),
  reportDueAt: z.string().min(1),
  endedAt: z.string().nullable(),
  status: z.enum(["PENDING", "SUBMITTED", "CANCELLED", "EXPIRED"]),
})
export type InspectorAssignment = z.infer<typeof inspectorAssignmentSchema>

export async function listInspectorAssignments(
  signal?: AbortSignal
): Promise<InspectorAssignment[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/inspector/assignments",
    { signal }
  )
  return z.array(inspectorAssignmentSchema).parse(data)
}

export const ALLOWED_REPORT_MIME_TYPES = [
  "image/jpeg",
  "image/png",
  "application/pdf",
] as const

export async function uploadInspectionReportFile(
  contractId: string,
  milestoneId: string,
  file: File,
  idempotencyKey: string
): Promise<StoredReportFile> {
  if (
    !ALLOWED_REPORT_MIME_TYPES.includes(
      file.type as (typeof ALLOWED_REPORT_MIME_TYPES)[number]
    )
  ) {
    throw new Error("Chỉ hỗ trợ tệp JPEG, PNG hoặc PDF.")
  }
  if (file.size < 1 || file.size > 10 * 1024 * 1024) {
    throw new Error("Kích thước tệp biên bản phải từ 1 byte đến 10 MB.")
  }
  const { data } = await apiClient.post<unknown>(
    `/api/v1/inspections/${encodeURIComponent(contractId)}/milestones/${encodeURIComponent(milestoneId)}/report-files`,
    file,
    {
      headers: {
        "Content-Type": file.type,
        "Idempotency-Key": idempotencyKey,
      },
      timeout: 60_000,
    }
  )
  return storedReportFileSchema.parse(data)
}

export interface NormalizedInspectionResultInput {
  measuredQuantityKg: number
  acceptedQuantityKg: number
  measurementStatus: "COMPLETE" | "INCONCLUSIVE"
  coffeeType: "ARABICA" | "ROBUSTA"
  moisturePercent: number
  foreignMatterPercent: number
  blackBrokenBeansPercent: number
  inconclusiveReasons?: string[]
  determinedAt: string
}

export interface SubmitInspectionReportInput extends NormalizedInspectionResultInput {
  reportFileId: string
}

export function buildNormalizedResult(input: NormalizedInspectionResultInput) {
  const reasons = input.inconclusiveReasons
    ?.map((s) => s.trim())
    .filter(Boolean)
  // InspectionSettlementResultV1: omit inconclusiveReasons when COMPLETE (never null or []).
  return {
    resultSchemaVersion: "1.0" as const,
    measuredQuantityKg: input.measuredQuantityKg,
    acceptedQuantityKg: input.acceptedQuantityKg,
    measurementStatus: input.measurementStatus,
    actualQualityMetrics: {
      commodity: "COFFEE" as const,
      type: input.coffeeType,
      moisturePercent: input.moisturePercent,
      foreignMatterPercent: input.foreignMatterPercent,
      blackBrokenBeansPercent: input.blackBrokenBeansPercent,
    },
    ...(input.measurementStatus === "INCONCLUSIVE" && reasons?.length
      ? { inconclusiveReasons: reasons }
      : {}),
    determinedAt: input.determinedAt,
  }
}

export function buildInspectionSubmissionBody(
  input: SubmitInspectionReportInput
) {
  return {
    reportFileId: input.reportFileId.trim(),
    normalizedResult: buildNormalizedResult(input),
  }
}

export async function submitInspectionReport(
  contractId: string,
  milestoneId: string,
  input: SubmitInspectionReportInput,
  idempotencyKey: string
): Promise<void> {
  const body = buildInspectionSubmissionBody(input)
  await apiClient.post(
    `/api/v1/inspections/${encodeURIComponent(contractId)}/milestones/${encodeURIComponent(milestoneId)}/reports`,
    body,
    {
      headers: {
        "Content-Type": "application/json",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
}

const inspectionErrors: Record<string, string> = {
  REPORT_FILE_NOT_UPLOADED:
    "Mã tệp biên bản chưa được tải lên cho đợt giao này.",
  REPORT_FILE_NOT_READY:
    "Tệp biên bản đang quét virus hoặc chưa sẵn sàng. Vui lòng thử lại sau vài giây.",
  REPORT_STATE_CONFLICT:
    "Trạng thái đợt giao hoặc mã giao dịch bị xung đột. Vui lòng kiểm tra lại.",
  REPORT_ALREADY_SIGNED:
    "Biên bản giám định cho tệp hoặc đợt giao này đã được ký nộp trước đó.",
  DEPENDENCY_UNAVAILABLE:
    "Dịch vụ tệp hoặc phân công giám định tạm thời không phản hồi.",
  FILE_TOO_LARGE: "Tệp biên bản vượt quá dung lượng cho phép.",
  VALIDATION_ERROR:
    "Dữ liệu biên bản chưa hợp lệ. Kiểm tra mã tệp, khối lượng và các chỉ số %.",
}

export function inspectionErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)
  if (Object.hasOwn(inspectionErrors, parsed.code)) {
    return inspectionErrors[parsed.code] ?? "Không nộp được biên bản."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403) {
    if (parsed.message.toLowerCase().includes("fresh")) {
      return "Thao tác nộp biên bản cần xác thực đăng nhập lại gần đây."
    }
    return "Bạn không có phân công giám định hợp lệ cho đợt giao này."
  }
  if (parsed.status === 413)
    return "Tệp vượt quá giới hạn dung lượng cho phép (tối đa 10 MiB)."
  if (parsed.status >= 500)
    return "Dịch vụ giám định tạm thời gặp sự cố. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message
}
