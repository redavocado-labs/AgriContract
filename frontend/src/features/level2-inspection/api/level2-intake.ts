import { z } from "zod"
import {
  ALLOWED_REPORT_MIME_TYPES,
  buildNormalizedResult,
  type NormalizedInspectionResultInput,
  type StoredReportFile,
} from "@/features/inspections"
import { apiClient } from "@/shared/api/client"

export const level2CommissionStatusEnum = z.enum([
  "REQUESTED",
  "CASE_ID_CONFIRMED",
  "REPORT_UNDER_REVIEW",
  "CONFIRMED",
])
export type Level2CommissionStatus = z.infer<typeof level2CommissionStatusEnum>

export const spfDkimResultEnum = z.enum(["PASS", "FAIL", "NONE"])
export type SpfDkimResult = z.infer<typeof spfDkimResultEnum>

export const externalVerificationStatusEnum = z.enum([
  "VERIFIED",
  "NOT_VERIFIED",
  "NOT_AVAILABLE",
])
export type ExternalVerificationStatus = z.infer<
  typeof externalVerificationStatusEnum
>

export const level2InspectionStatusSchema = z.object({
  commissionId: z.string().min(1),
  org: z.string().min(1),
  status: level2CommissionStatusEnum,
  requestedAt: z.string().min(1),
  reportDueAt: z.string().min(1),
  caseId: z.string().nullable(),
  confirmedAt: z.string().nullable(),
})
export type Level2InspectionStatus = z.infer<typeof level2InspectionStatusSchema>

export const level2CommissionSchema = z.object({
  commissionId: z.string().min(1),
  contractId: z.string().min(1),
  milestoneId: z.string().min(1),
  org: z.string().min(1),
  status: level2CommissionStatusEnum,
  requestedAt: z.string().min(1),
  reportDueAt: z.string().min(1),
  caseId: z.string().nullable(),
})
export type Level2Commission = z.infer<typeof level2CommissionSchema>

export const level2EmailNoticeSchema = z.object({
  emailNoticeId: z.string().min(1),
  senderDomain: z.string().min(1),
  spfDkimResult: spfDkimResultEnum,
  subject: z.string(),
  snippet: z.string(),
  receivedAt: z.string().min(1),
  suggestedCommissionId: z.string().nullable(),
  suggestedCaseId: z.string().nullable(),
  handled: z.boolean(),
})
export type Level2EmailNotice = z.infer<typeof level2EmailNoticeSchema>

export const level2PendingReportSchema = z.object({
  reportId: z.string().min(1),
  fileId: z.string().min(1),
  reportFileHash: z.string().regex(/^[a-f0-9]{64}$/),
  receivedAt: z.string().min(1),
  senderDomain: z.string().min(1),
  spfDkimResult: spfDkimResultEnum,
  subject: z.string(),
  commissionId: z.string().nullable(),
  contractId: z.string().nullable(),
  milestoneId: z.string().nullable(),
})
export type Level2PendingReport = z.infer<typeof level2PendingReportSchema>

/** One mail or attachment the intake could not take; null fields are only named in `reason`. */
export const emailIntakeFailureSchema = z.object({
  id: z.string().min(1),
  receivedAt: z.string().min(1),
  reason: z.string(),
  senderDomain: z.string().nullish(),
  subject: z.string().nullish(),
  attachmentName: z.string().nullish(),
})
export type EmailIntakeFailure = z.infer<typeof emailIntakeFailureSchema>

export const emailIntakeFailurePageSchema = z.object({
  content: z.array(emailIntakeFailureSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
})
export type EmailIntakeFailurePage = z.infer<
  typeof emailIntakeFailurePageSchema
>

const storedFileAcceptedSchema = z.object({
  fileId: z.string().min(1),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
})

export async function getLevel2InspectionStatus(
  contractId: string,
  milestoneId: string,
  signal?: AbortSignal
): Promise<Level2InspectionStatus> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/inspections/${encodeURIComponent(contractId)}/milestones/${encodeURIComponent(milestoneId)}/level2`,
    { signal }
  )
  return level2InspectionStatusSchema.parse(data)
}

export async function listLevel2Commissions(
  status?: Level2CommissionStatus,
  signal?: AbortSignal
): Promise<Level2Commission[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/inspections/level2/commissions",
    { params: status ? { status } : undefined, signal }
  )
  return z.array(level2CommissionSchema).parse(data)
}

export async function confirmLevel2CommissionCaseId(
  commissionId: string,
  input: { caseId: string; emailNoticeId?: string },
  idempotencyKey: string
): Promise<Level2Commission> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/inspections/level2/commissions/${encodeURIComponent(commissionId)}/case-id`,
    {
      caseId: input.caseId.trim(),
      ...(input.emailNoticeId ? { emailNoticeId: input.emailNoticeId } : {}),
    },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return level2CommissionSchema.parse(data)
}

export async function listLevel2EmailNotices(
  handled = false,
  signal?: AbortSignal
): Promise<Level2EmailNotice[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/inspections/level2/email-notices",
    { params: { handled }, signal }
  )
  return z.array(level2EmailNoticeSchema).parse(data)
}

/** Owned by file-service; newest first. */
export async function listEmailIntakeFailures(
  page: number,
  size: number,
  signal?: AbortSignal
): Promise<EmailIntakeFailurePage> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/files/email-intake-failures",
    { params: { page, size }, signal }
  )
  return emailIntakeFailurePageSchema.parse(data)
}

export async function listPendingLevel2Reports(
  signal?: AbortSignal
): Promise<Level2PendingReport[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/inspections/level2/reports",
    { signal }
  )
  return z.array(level2PendingReportSchema).parse(data)
}

/** The first download by an OPERATOR marks the report as opened; reviewLevel2Report is 409 before that. */
export async function downloadLevel2ReportFile(reportId: string): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(
    `/api/v1/admin/inspections/level2/reports/${encodeURIComponent(reportId)}/file`,
    { responseType: "blob", timeout: 60_000 }
  )
  return data
}

export type ReviewLevel2ReportInput =
  | {
      decision: "APPROVE"
      commissionId: string
      normalizedResult: NormalizedInspectionResultInput
      externalVerificationStatus?: ExternalVerificationStatus
    }
  | {
      decision: "REJECT"
      commissionId: string
    }

export async function reviewLevel2Report(
  reportId: string,
  input: ReviewLevel2ReportInput,
  idempotencyKey: string
): Promise<void> {
  const body =
    input.decision === "APPROVE"
      ? {
          decision: "APPROVE" as const,
          commissionId: input.commissionId,
          normalizedResult: buildNormalizedResult(input.normalizedResult),
          ...(input.externalVerificationStatus
            ? { externalVerificationStatus: input.externalVerificationStatus }
            : {}),
        }
      : {
          decision: "REJECT" as const,
          commissionId: input.commissionId,
        }
  await apiClient.post(
    `/api/v1/admin/inspections/level2/reports/${encodeURIComponent(reportId)}/review`,
    body,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function uploadLevel2ManualReportFile(
  commissionId: string,
  file: File,
  idempotencyKey: string
): Promise<StoredReportFile> {
  if (
    !ALLOWED_REPORT_MIME_TYPES.includes(
      file.type as (typeof ALLOWED_REPORT_MIME_TYPES)[number]
    )
  ) {
    throw new Error("Chỉ hỗ trợ tệp PDF, JPEG hoặc PNG.")
  }
  if (file.size < 1 || file.size > 10 * 1024 * 1024) {
    throw new Error("Kích thước tệp báo cáo phải từ 1 byte đến 10 MiB.")
  }
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/inspections/level2/commissions/${encodeURIComponent(commissionId)}/manual-report-files`,
    file,
    {
      headers: {
        "Content-Type": file.type,
        "Idempotency-Key": idempotencyKey,
      },
      timeout: 60_000,
    }
  )
  return storedFileAcceptedSchema.parse(data)
}

export async function submitLevel2ManualReport(
  commissionId: string,
  input: {
    fileId: string
    normalizedResult: NormalizedInspectionResultInput
    externalVerificationStatus?: ExternalVerificationStatus
  },
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/inspections/level2/commissions/${encodeURIComponent(commissionId)}/manual-reports`,
    {
      fileId: input.fileId.trim(),
      normalizedResult: buildNormalizedResult(input.normalizedResult),
      ...(input.externalVerificationStatus
        ? { externalVerificationStatus: input.externalVerificationStatus }
        : {}),
    },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}
