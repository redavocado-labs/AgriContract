import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import {
  confirmLevel2CommissionCaseId,
  getLevel2InspectionStatus,
  listEmailIntakeFailures,
  listLevel2Commissions,
  listLevel2EmailNotices,
  listPendingLevel2Reports,
  reviewLevel2Report,
  submitLevel2ManualReport,
  uploadLevel2ManualReportFile,
  type ExternalVerificationStatus,
  type Level2CommissionStatus,
  type ReviewLevel2ReportInput,
} from "../api/level2-intake"
import type { NormalizedInspectionResultInput } from "@/features/inspections"
import { isLevel2ConflictError } from "../lib/errors"

export const level2StatusKey = (contractId: string, milestoneId: string) =>
  ["level2-status", contractId, milestoneId] as const
export const level2CommissionsKey = (status?: Level2CommissionStatus) =>
  ["level2-commissions", status ?? "ALL"] as const
export const level2EmailNoticesKey = (handled = false) =>
  ["level2-email-notices", handled] as const
export const level2PendingReportsKey = ["level2-pending-reports"] as const

export function useLevel2InspectionStatus(
  contractId: string,
  milestoneId: string,
  enabled = true
) {
  return useQuery({
    queryKey: level2StatusKey(contractId, milestoneId),
    queryFn: async ({ signal }) => {
      try {
        return await getLevel2InspectionStatus(contractId, milestoneId, signal)
      } catch (failure) {
        if (parseApiError(failure).status === 404) return null
        throw failure
      }
    },
    enabled: enabled && !!contractId && !!milestoneId,
    retry: false,
  })
}

export function useLevel2Commissions(
  status?: Level2CommissionStatus,
  enabled = true
) {
  return useQuery({
    queryKey: level2CommissionsKey(status),
    queryFn: ({ signal }) => listLevel2Commissions(status, signal),
    enabled,
    retry: false,
  })
}

export function useLevel2EmailNotices(handled = false, enabled = true) {
  return useQuery({
    queryKey: level2EmailNoticesKey(handled),
    queryFn: ({ signal }) => listLevel2EmailNotices(handled, signal),
    enabled,
    retry: false,
  })
}

export function useEmailIntakeFailures(page: number, size: number) {
  return useQuery({
    queryKey: ["level2-intake-failures", page, size] as const,
    queryFn: ({ signal }) => listEmailIntakeFailures(page, size, signal),
    placeholderData: keepPreviousData,
    retry: false,
  })
}

export function usePendingLevel2Reports(enabled = true) {
  return useQuery({
    queryKey: level2PendingReportsKey,
    queryFn: ({ signal }) => listPendingLevel2Reports(signal),
    enabled,
    retry: false,
  })
}

export function useConfirmLevel2CaseId() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      commissionId,
      caseId,
      emailNoticeId,
      idempotencyKey,
    }: {
      commissionId: string
      caseId: string
      emailNoticeId?: string
      idempotencyKey: string
    }) =>
      confirmLevel2CommissionCaseId(
        commissionId,
        { caseId, emailNoticeId },
        idempotencyKey
      ),
    onSettled: (_data, error) => {
      if (!error || isLevel2ConflictError(error)) {
        void cache.invalidateQueries({ queryKey: ["level2-commissions"] })
        void cache.invalidateQueries({ queryKey: ["level2-email-notices"] })
      }
    },
  })
}

export function useReviewLevel2Report() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      reportId,
      input,
      idempotencyKey,
    }: {
      reportId: string
      input: ReviewLevel2ReportInput
      idempotencyKey: string
    }) => reviewLevel2Report(reportId, input, idempotencyKey),
    onSettled: (_data, error) => {
      if (!error || isLevel2ConflictError(error)) {
        void cache.invalidateQueries({ queryKey: level2PendingReportsKey })
        void cache.invalidateQueries({ queryKey: ["level2-commissions"] })
        void cache.invalidateQueries({ queryKey: ["level2-status"] })
      }
    },
  })
}

export function useUploadLevel2ManualFile() {
  return useMutation({
    mutationFn: ({
      commissionId,
      file,
      idempotencyKey,
    }: {
      commissionId: string
      file: File
      idempotencyKey: string
    }) => uploadLevel2ManualReportFile(commissionId, file, idempotencyKey),
  })
}

export function useSubmitLevel2ManualReport() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      commissionId,
      fileId,
      normalizedResult,
      externalVerificationStatus,
      idempotencyKey,
    }: {
      commissionId: string
      fileId: string
      normalizedResult: NormalizedInspectionResultInput
      externalVerificationStatus?: ExternalVerificationStatus
      idempotencyKey: string
    }) =>
      submitLevel2ManualReport(
        commissionId,
        { fileId, normalizedResult, externalVerificationStatus },
        idempotencyKey
      ),
    onSettled: (_data, error) => {
      if (!error || isLevel2ConflictError(error)) {
        void cache.invalidateQueries({ queryKey: ["level2-commissions"] })
        void cache.invalidateQueries({ queryKey: level2PendingReportsKey })
        void cache.invalidateQueries({ queryKey: ["level2-status"] })
      }
    },
  })
}
