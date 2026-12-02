import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  concludePlotEudrReview,
  decideEvidenceDocumentRequest,
  getListingEudrAssessment,
  getPlotEudrAssessment,
  listContractEvidencePackages,
  listEvidenceDocumentRequests,
  listEvidencePackagesForOperator,
  regenerateEvidencePackageFiles,
  requestEvidenceOriginalDocuments,
  uploadPlotLegalDocument,
  type PlotEudrConclusionRequest,
} from "../api/eudr"

export const eudrKeys = {
  all: ["eudr"] as const,
  plot: (registryEntryId: string) => ["eudr", "plot", registryEntryId] as const,
  listing: (listingId: string) => ["eudr", "listing", listingId] as const,
  contractPackages: (contractId: string) =>
    ["eudr", "packages", contractId] as const,
  docRequests: (packageId: string) =>
    ["eudr", "doc-requests", packageId] as const,
  operatorPackages: (status?: string) =>
    ["eudr", "operator-packages", status ?? "ALL"] as const,
}

export function usePlotEudrAssessment(registryEntryId: string, enabled = true) {
  return useQuery({
    queryKey: eudrKeys.plot(registryEntryId),
    queryFn: ({ signal }) => getPlotEudrAssessment(registryEntryId, signal),
    enabled: Boolean(registryEntryId) && enabled,
  })
}

export function useUploadPlotLegalDocument(registryEntryId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      kind,
      file,
    }: {
      kind: "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER"
      file: File
    }) => uploadPlotLegalDocument(registryEntryId, kind, file),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: eudrKeys.plot(registryEntryId) })
    },
  })
}

export function useListingEudrAssessment(listingId: string, enabled = true) {
  return useQuery({
    queryKey: eudrKeys.listing(listingId),
    queryFn: ({ signal }) => getListingEudrAssessment(listingId, signal),
    enabled: Boolean(listingId) && enabled,
  })
}

export function useConcludePlotEudrReview() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      reviewId,
      payload,
    }: {
      reviewId: string
      payload: PlotEudrConclusionRequest
    }) => concludePlotEudrReview(reviewId, payload),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: eudrKeys.all })
      void qc.invalidateQueries({ queryKey: ["plot-reviews"] })
    },
  })
}

export function useContractEvidencePackages(
  contractId: string,
  enabled = true
) {
  return useQuery({
    queryKey: eudrKeys.contractPackages(contractId),
    queryFn: ({ signal }) => listContractEvidencePackages(contractId, signal),
    enabled: Boolean(contractId) && enabled,
  })
}

export function useEvidenceDocumentRequests(packageId: string, enabled = true) {
  return useQuery({
    queryKey: eudrKeys.docRequests(packageId),
    queryFn: ({ signal }) => listEvidenceDocumentRequests(packageId, signal),
    enabled: Boolean(packageId) && enabled,
  })
}

export function useRequestEvidenceOriginalDocuments(
  contractId: string,
  packageId: string
) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      reason,
      plotIds,
    }: {
      reason: string
      plotIds?: string[]
    }) => requestEvidenceOriginalDocuments(packageId, reason, plotIds),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: eudrKeys.docRequests(packageId) })
      void qc.invalidateQueries({
        queryKey: eudrKeys.contractPackages(contractId),
      })
    },
  })
}

export function useDecideEvidenceDocumentRequest(
  contractId: string,
  packageId: string
) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      requestId,
      approve,
      note,
    }: {
      requestId: string
      approve: boolean
      note?: string
    }) => decideEvidenceDocumentRequest(packageId, requestId, approve, note),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: eudrKeys.docRequests(packageId) })
      void qc.invalidateQueries({
        queryKey: eudrKeys.contractPackages(contractId),
      })
    },
  })
}

export function useOperatorEvidencePackages(
  status?: "FROZEN" | "FINAL" | "GENERATION_FAILED"
) {
  return useQuery({
    queryKey: eudrKeys.operatorPackages(status),
    queryFn: ({ signal }) =>
      listEvidencePackagesForOperator({ status, page: 0, size: 20 }, signal),
  })
}

export function useRegenerateEvidencePackage() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (packageId: string) =>
      regenerateEvidencePackageFiles(packageId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: eudrKeys.all })
    },
  })
}
