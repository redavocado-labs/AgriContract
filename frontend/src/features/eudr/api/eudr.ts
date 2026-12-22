import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"

export const eudrStatusSchema = z.enum([
  "PASS",
  "NOT_PASS",
  "INCONCLUSIVE",
  "PENDING",
])
export type EudrStatus = z.infer<typeof eudrStatusSchema>

export const satelliteChangeSchema = z.enum([
  "NOT_RUN",
  "PENDING",
  "NONE",
  "DETECTED",
  "INSUFFICIENT_DATA",
])
export type SatelliteChange = z.infer<typeof satelliteChangeSchema>

export const sellerResponsibilitySchema = z.enum([
  "NOT_INVOLVED",
  "INVOLVED",
  "UNKNOWN",
])
export type SellerResponsibility = z.infer<typeof sellerResponsibilitySchema>

export const legalLandUseSchema = z.enum([
  "CONFIRMED",
  "NOT_CONFIRMED",
  "UNKNOWN",
])
export type LegalLandUse = z.infer<typeof legalLandUseSchema>

export const plotEudrLabelsSchema = z.object({
  eudrStatus: eudrStatusSchema,
  satelliteChange: satelliteChangeSchema,
  sellerResponsibility: sellerResponsibilitySchema,
  legalLandUse: legalLandUseSchema,
  lastCheckedAt: z.string().nullable().optional().default(null),
  changeYear: z.number().int().nullable().optional().default(null),
  changeAreaHectares: z.number().nullable().optional().default(null),
  ruleVersion: z.string().nullable().optional().default(null),
  operatorConcludedAt: z.string().nullable().optional().default(null),
})
export type PlotEudrLabels = z.infer<typeof plotEudrLabelsSchema>

export const layer2QuestionSchema = z.object({
  question: z.enum([
    "TREE_COVER_2020",
    "COMMODITY_2020",
    "DISTURBANCE_BEFORE_2021",
    "DISTURBANCE_AFTER_2020",
  ]),
  answer: z.boolean(),
  thresholdPercent: z.number(),
  datasets: z.array(
    z.object({
      name: z.string(),
      coveragePercent: z.number(),
    })
  ),
})
export type Layer2Question = z.infer<typeof layer2QuestionSchema>

export const plotLegalDocumentSchema = z.object({
  fileId: z.string().min(1),
  kind: z.enum([
    "LAND_USE_CERTIFICATE",
    "LOCAL_AUTHORITY_LETTER",
    "CADASTRAL_EXTRACT",
  ]),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
  checkedAgainstPlot: z.boolean().nullable().optional().default(null),
  uploadedAt: z.string(),
})
export type PlotLegalDocument = z.infer<typeof plotLegalDocumentSchema>

export const plotEudrAssessmentSchema = z.object({
  registryEntryId: z.string().min(1),
  layer1: z.object({
    geoRiskLevel: z
      .enum(["LOW_RISK", "HIGH_RISK", "INCONCLUSIVE"])
      .nullable()
      .optional()
      .default(null),
    datasetVersion: z.string().nullable().optional().default(null),
  }),
  labels: plotEudrLabelsSchema,
  layer2Questions: z.array(layer2QuestionSchema).default([]),
  legalDocuments: z.array(plotLegalDocumentSchema).optional().default([]),
})
export type PlotEudrAssessment = z.infer<typeof plotEudrAssessmentSchema>

export const listingEudrAssessmentSchema = z.object({
  listingId: z.string().min(1),
  eudrStatus: eudrStatusSchema,
  badge: z.enum([
    "Đạt sàng lọc",
    "Đang xác minh biến động",
    "Chưa đạt sàng lọc EUDR",
    "Chưa đủ dữ liệu",
  ]),
  plots: z.array(
    z.object({
      registryEntryId: z.string().min(1),
      householdLabel: z.string(),
      labels: plotEudrLabelsSchema,
      layersRun: z.array(z.enum(["LAYER_1", "LAYER_2", "LAYER_3"])),
      secondaryBadges: z.array(z.string()),
      dataSources: z.array(z.string()).optional().default([]),
    })
  ),
  disclaimer: z
    .string()
    .optional()
    .default(
      "Kết quả sàng lọc hỗ trợ due diligence, không phải xác nhận tuân thủ EUDR."
    ),
})
export type ListingEudrAssessment = z.infer<typeof listingEudrAssessmentSchema>

export type PlotEudrEvidenceType =
  | "HISTORICAL_SATELLITE_IMAGERY"
  | "FIELD_PHOTO"
  | "LAND_USE_CERTIFICATE"
  | "LOCAL_AUTHORITY_LETTER"
  | "CADASTRAL_EXTRACT"

export interface PlotEudrConclusionRequest {
  eudrConclusion:
    | "NOT_DEFORESTATION"
    | "DEFORESTATION_CONFIRMED"
    | "STILL_INSUFFICIENT"
  notDeforestationReason?:
    | "COFFEE_RENOVATION"
    | "SATELLITE_DATA_ERROR"
    | "CHANGE_BEFORE_2021"
    | "OTHER_NON_AGRICULTURAL_CHANGE"
    | null
  sellerResponsibility: SellerResponsibility
  legalLandUse: LegalLandUse
  evidence: Array<{ type: PlotEudrEvidenceType; reference: string }>
  note: string
}

export const evidencePackageFileFormatSchema = z.enum([
  "PDF",
  "GEOJSON",
  "CSV",
  "ORIGINALS_ZIP",
])
export type EvidencePackageFileFormat = z.infer<
  typeof evidencePackageFileFormatSchema
>

export const evidencePackageSchema = z.object({
  packageId: z.string().min(1),
  contractId: z.string().min(1),
  kind: z
    .enum(["MAIN", "ORIGINAL_DOCUMENTS_SUPPLEMENT"])
    .optional()
    .default("MAIN"),
  status: z.enum(["FROZEN", "FINAL", "GENERATION_FAILED"]),
  packageHash: z.string(),
  chainRecordId: z.string().nullable().optional().default(null),
  frozenAt: z.string(),
  finalizedAt: z.string().nullable().optional().default(null),
  files: z
    .array(
      z.object({
        format: evidencePackageFileFormatSchema,
        sha256: z.string(),
      })
    )
    .optional()
    .default([]),
  eudrStatusAtFreeze: eudrStatusSchema.optional().default("PASS"),
  includesOriginalDocuments: z.boolean(),
  title: z
    .string()
    .optional()
    .default("EUDR evidence package / DDS-supporting export"),
})
export type EvidencePackage = z.infer<typeof evidencePackageSchema>

export const evidencePackagePageSchema = z.object({
  content: z.array(evidencePackageSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
})
export type EvidencePackagePage = z.infer<typeof evidencePackagePageSchema>

export const evidenceDocumentRequestSchema = z.object({
  requestId: z.string().min(1),
  packageId: z.string().min(1),
  status: z.enum(["PENDING", "APPROVED", "REFUSED"]),
  reason: z.string(),
  plotIds: z.array(z.string()).optional().default([]),
  requestedAt: z.string(),
  decidedAt: z.string().nullable().optional().default(null),
  supplementPackageId: z.string().nullable().optional().default(null),
})
export type EvidenceDocumentRequest = z.infer<
  typeof evidenceDocumentRequestSchema
>

export async function getPlotEudrAssessment(
  registryEntryId: string,
  signal?: AbortSignal
): Promise<PlotEudrAssessment> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}/eudr-assessment`,
    { signal }
  )
  return plotEudrAssessmentSchema.parse(data)
}

export async function uploadPlotLegalDocument(
  registryEntryId: string,
  kind: "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER",
  file: File,
  idempotencyKey = newIdempotencyKey()
): Promise<{ fileId: string; status: string }> {
  const { data } = await apiClient.post<{ fileId: string; status: string }>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}/legal-documents`,
    file,
    {
      params: { kind },
      headers: {
        "Content-Type": file.type || "application/pdf",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return data
}

export async function getListingEudrAssessment(
  listingId: string,
  signal?: AbortSignal
): Promise<ListingEudrAssessment> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/listings/${encodeURIComponent(listingId)}/eudr-assessment`,
    { signal }
  )
  return listingEudrAssessmentSchema.parse(data)
}

export async function concludePlotEudrReview(
  reviewId: string,
  payload: PlotEudrConclusionRequest,
  idempotencyKey = newIdempotencyKey()
): Promise<unknown> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/admin/plot-reviews/${encodeURIComponent(reviewId)}/eudr-conclusion`,
    payload,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return data
}

export async function listContractEvidencePackages(
  contractId: string,
  signal?: AbortSignal
): Promise<EvidencePackage[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/eudr/evidence-packages",
    { params: { contractId }, signal }
  )
  return z.array(evidencePackageSchema).parse(data)
}

export async function downloadEvidencePackageFile(
  packageId: string,
  format: EvidencePackageFileFormat
): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(
    `/api/v1/eudr/evidence-packages/${encodeURIComponent(packageId)}/files/${encodeURIComponent(format)}`,
    { responseType: "blob" }
  )
  return data
}

export async function listEvidenceDocumentRequests(
  packageId: string,
  signal?: AbortSignal
): Promise<EvidenceDocumentRequest[]> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/eudr/evidence-packages/${encodeURIComponent(packageId)}/document-requests`,
    { signal }
  )
  return z.array(evidenceDocumentRequestSchema).parse(data)
}

export async function requestEvidenceOriginalDocuments(
  packageId: string,
  reason: string,
  plotIds: string[] = [],
  idempotencyKey = newIdempotencyKey()
): Promise<EvidenceDocumentRequest> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/eudr/evidence-packages/${encodeURIComponent(packageId)}/document-requests`,
    { reason, plotIds },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return evidenceDocumentRequestSchema.parse(data)
}

export async function decideEvidenceDocumentRequest(
  packageId: string,
  requestId: string,
  approve: boolean,
  note?: string,
  idempotencyKey = newIdempotencyKey()
): Promise<EvidenceDocumentRequest> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/eudr/evidence-packages/${encodeURIComponent(packageId)}/document-requests/${encodeURIComponent(requestId)}/decision`,
    { approve, note: note?.trim() || null },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return evidenceDocumentRequestSchema.parse(data)
}

export async function listEvidencePackagesForOperator(
  params: { status?: "FROZEN" | "FINAL" | "GENERATION_FAILED"; page?: number; size?: number } = {},
  signal?: AbortSignal
): Promise<EvidencePackagePage> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/admin/eudr/evidence-packages",
    {
      params: {
        ...(params.status ? { status: params.status } : {}),
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
      signal,
    }
  )
  return evidencePackagePageSchema.parse(data)
}

export async function regenerateEvidencePackageFiles(
  packageId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/eudr/evidence-packages/${encodeURIComponent(packageId)}/regeneration`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}
