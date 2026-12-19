import { http, HttpResponse } from "msw"
import {
  KYC_CONTENT_TYPES,
  KYC_MAX_BYTES,
  KYC_MAX_DOCUMENTS,
  kycDocumentTypes,
  type KycDocument,
  type KycDocumentType,
} from "@/features/kyc/api/kyc-documents"

// TODO(api): kyc-documents (#748) — delete once backend PR #948 is merged to main.
const DEFAULT_DOCUMENTS: KycDocument[] = [
  {
    documentId: "aaaaaaaa-1111-4111-8111-111111111101",
    type: "BUSINESS_LICENSE",
    contentType: "application/pdf",
    sizeBytes: 2_516_582,
    status: "READY",
    uploadedAt: "2026-12-19T08:30:00Z",
    fileName: "giay-phep-kinh-doanh.pdf",
  },
  {
    documentId: "aaaaaaaa-1111-4111-8111-111111111102",
    type: "AUTHORIZATION_LETTER",
    contentType: "image/jpeg",
    sizeBytes: 870_400,
    status: "PROCESSING",
    uploadedAt: "2026-12-19T09:15:00Z",
    fileName: "giay-uy-quyen-dai-dien.jpg",
  },
  {
    documentId: "aaaaaaaa-1111-4111-8111-111111111103",
    type: "OTHER",
    contentType: "image/png",
    sizeBytes: 420_000,
    status: "FAILED",
    uploadedAt: "2026-12-19T07:45:00Z",
    fileName: "ban-chup-loi.png",
  },
]

let documentsStore: KycDocument[] = DEFAULT_DOCUMENTS.map((doc) => ({ ...doc }))
let idempotencyUploads = new Map<string, KycDocument>()

export function resetKycDocumentMocks(initial?: KycDocument[]) {
  const source = initial ?? DEFAULT_DOCUMENTS
  documentsStore = source.map((doc) => ({ ...doc }))
  idempotencyUploads = new Map()
}

function errorEnvelope(status: number, code: string, message: string, path: string) {
  return HttpResponse.json(
    {
      timestamp: new Date().toISOString(),
      status,
      error: code,
      code,
      message,
      path,
      traceId: "mock-trace-kyc-docs",
    },
    { status }
  )
}

function downloadDocumentResponse(documentId: string, path: string) {
  const found = documentsStore.find((doc) => doc.documentId === documentId)
  if (!found) {
    return errorEnvelope(404, "NOT_FOUND", "Document not found", path)
  }
  if (found.status === "PROCESSING") {
    return errorEnvelope(
      409,
      "FILE_NOT_READY",
      "Document is still being scanned",
      path
    )
  }
  if (found.status === "FAILED") {
    return errorEnvelope(
      409,
      "FILE_REJECTED",
      "Document failed malware scan",
      path
    )
  }
  const bytes = new TextEncoder().encode(`mock-kyc-document:${found.documentId}`)
  return new HttpResponse(bytes, {
    status: 200,
    headers: {
      "Content-Type": found.contentType,
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
    },
  })
}

export const kycDocumentHandlers = [
  // TODO(api): kyc-documents (listMyKycDocuments)
  http.get("*/api/v1/users/me/kyc-documents", () => {
    return HttpResponse.json(documentsStore)
  }),

  // TODO(api): kyc-documents (uploadMyKycDocument)
  http.post("*/api/v1/users/me/kyc-documents", async ({ request }) => {
    const url = new URL(request.url)
    const path = url.pathname
    const type = url.searchParams.get("type")
    const idempotencyKey = request.headers.get("Idempotency-Key")
    const contentType = request.headers.get("Content-Type")?.split(";")[0]?.trim()

    if (!idempotencyKey) {
      return errorEnvelope(
        400,
        "VALIDATION_FAILED",
        "Missing Idempotency-Key header",
        path
      )
    }
    const existing = idempotencyUploads.get(idempotencyKey)
    if (existing) {
      return HttpResponse.json(existing, { status: 202 })
    }
    if (!type || !kycDocumentTypes.includes(type as KycDocumentType)) {
      return errorEnvelope(400, "VALIDATION_FAILED", "Invalid document type", path)
    }
    if (
      !contentType ||
      !KYC_CONTENT_TYPES.includes(
        contentType as (typeof KYC_CONTENT_TYPES)[number]
      )
    ) {
      return errorEnvelope(400, "VALIDATION_FAILED", "Unsupported content type", path)
    }
    const bytes = new Uint8Array(await request.arrayBuffer())
    if (bytes.byteLength <= 0) {
      return errorEnvelope(400, "VALIDATION_FAILED", "Empty file", path)
    }
    if (bytes.byteLength > KYC_MAX_BYTES) {
      return errorEnvelope(413, "FILE_TOO_LARGE", "File exceeds 10 MiB", path)
    }
    if (documentsStore.length >= KYC_MAX_DOCUMENTS) {
      return errorEnvelope(
        409,
        "KYC_DOCUMENT_LIMIT_REACHED",
        "Maximum 10 KYC documents",
        path
      )
    }

    const created: KycDocument = {
      documentId: crypto.randomUUID(),
      type: type as KycDocumentType,
      contentType: contentType as KycDocument["contentType"],
      sizeBytes: bytes.byteLength,
      status: "PROCESSING",
      uploadedAt: new Date().toISOString(),
    }
    documentsStore = [created, ...documentsStore]
    idempotencyUploads.set(idempotencyKey, created)
    return HttpResponse.json(created, { status: 202 })
  }),

  // TODO(api): kyc-documents (downloadMyKycDocument)
  http.get("*/api/v1/users/me/kyc-documents/:documentId", ({ params, request }) => {
    const documentId = String(params.documentId)
    return downloadDocumentResponse(documentId, new URL(request.url).pathname)
  }),

  // TODO(api): kyc-documents (deleteMyKycDocument)
  http.delete(
    "*/api/v1/users/me/kyc-documents/:documentId",
    ({ params, request }) => {
      const documentId = String(params.documentId)
      const exists = documentsStore.some((doc) => doc.documentId === documentId)
      if (!exists) {
        return errorEnvelope(
          404,
          "NOT_FOUND",
          "Document not found",
          new URL(request.url).pathname
        )
      }
      documentsStore = documentsStore.filter(
        (doc) => doc.documentId !== documentId
      )
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): kyc-documents (resubmitMyKyc)
  http.post("*/api/v1/users/me/kyc/resubmit", ({ request }) => {
    const path = new URL(request.url).pathname
    if (!request.headers.get("Idempotency-Key")) {
      return errorEnvelope(
        400,
        "VALIDATION_FAILED",
        "Missing Idempotency-Key header",
        path
      )
    }
    const hasReadyLicense = documentsStore.some(
      (doc) => doc.type === "BUSINESS_LICENSE" && doc.status === "READY"
    )
    if (!hasReadyLicense) {
      return errorEnvelope(
        409,
        "KYC_DOCUMENTS_MISSING",
        "At least one READY BUSINESS_LICENSE is required",
        path
      )
    }
    return new HttpResponse(null, { status: 204 })
  }),

  // TODO(api): kyc-documents (listKycDocumentsForReview)
  http.get("*/api/v1/admin/users/:userId/kyc-documents", () => {
    return HttpResponse.json(documentsStore)
  }),

  // TODO(api): kyc-documents (downloadKycDocument)
  http.get(
    "*/api/v1/admin/users/:userId/kyc-documents/:documentId",
    ({ params, request }) => {
      const documentId = String(params.documentId)
      return downloadDocumentResponse(documentId, new URL(request.url).pathname)
    }
  ),
]
