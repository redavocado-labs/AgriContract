import axios from "axios"
import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const kycDocumentTypes = [
  "BUSINESS_LICENSE",
  "AUTHORIZATION_LETTER",
  "OTHER",
] as const
export type KycDocumentType = (typeof kycDocumentTypes)[number]

export const KYC_MAX_BYTES = 10 * 1024 * 1024
export const KYC_CONTENT_TYPES = [
  "image/jpeg",
  "image/png",
  "application/pdf",
] as const
export const KYC_MAX_DOCUMENTS = 10

export const kycDocumentSchema = z.object({
  documentId: z.string().min(1),
  type: z.enum(kycDocumentTypes),
  contentType: z.enum(KYC_CONTENT_TYPES),
  sizeBytes: z.number().int().min(1).max(KYC_MAX_BYTES),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
  uploadedAt: z.string().min(1),
  fileName: z.string().max(255).optional(),
})
export type KycDocument = z.infer<typeof kycDocumentSchema>

const kycDocumentListSchema = z.array(kycDocumentSchema)

const CONTENT_TYPE_EXT: Record<KycDocument["contentType"], string> = {
  "application/pdf": ".pdf",
  "image/jpeg": ".jpg",
  "image/png": ".png",
}

async function decodeBinaryError(error: unknown): Promise<never> {
  if (axios.isAxiosError(error) && error.response) {
    try {
      const payload = error.response.data
      if (payload instanceof Blob) {
        error.response.data = JSON.parse(await payload.text()) as unknown
      } else if (payload instanceof ArrayBuffer) {
        error.response.data = JSON.parse(
          new TextDecoder().decode(payload)
        ) as unknown
      } else if (ArrayBuffer.isView(payload)) {
        error.response.data = JSON.parse(
          new TextDecoder().decode(payload)
        ) as unknown
      }
    } catch {
      // Keep original response payload when body is not JSON.
    }
  }
  throw error
}

function toBlob(data: ArrayBuffer | Blob, contentType?: string): Blob {
  if (data instanceof Blob) return data
  return new Blob([data], {
    type: contentType || "application/octet-stream",
  })
}

export async function listMyKycDocuments(
  signal?: AbortSignal
): Promise<KycDocument[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/users/me/kyc-documents",
    { signal }
  )
  return kycDocumentListSchema.parse(data)
}

export async function uploadMyKycDocument(
  file: File,
  type: KycDocumentType,
  idempotencyKey: string
): Promise<KycDocument> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/users/me/kyc-documents",
    file,
    {
      params: { type },
      headers: {
        "Content-Type": file.type,
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return kycDocumentSchema.parse(data)
}

export async function downloadMyKycDocument(documentId: string): Promise<Blob> {
  try {
    const response = await apiClient.get<ArrayBuffer>(
      `/api/v1/users/me/kyc-documents/${encodeURIComponent(documentId)}`,
      { responseType: "arraybuffer" }
    )
    const contentType =
      typeof response.headers?.["content-type"] === "string"
        ? response.headers["content-type"]
        : undefined
    return toBlob(response.data, contentType)
  } catch (error) {
    return decodeBinaryError(error)
  }
}

export async function deleteMyKycDocument(documentId: string): Promise<void> {
  try {
    await apiClient.delete(
      `/api/v1/users/me/kyc-documents/${encodeURIComponent(documentId)}`
    )
  } catch (error) {
    if (parseApiError(error).status === 404) return
    throw error
  }
}

export async function resubmitMyKyc(idempotencyKey: string): Promise<void> {
  await apiClient.post("/api/v1/users/me/kyc/resubmit", undefined, {
    headers: { "Idempotency-Key": idempotencyKey },
  })
}

export async function listKycDocumentsForReview(
  userId: string,
  signal?: AbortSignal
): Promise<KycDocument[]> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/admin/users/${encodeURIComponent(userId)}/kyc-documents`,
    { signal }
  )
  return kycDocumentListSchema.parse(data)
}

export async function downloadKycDocument(
  userId: string,
  documentId: string
): Promise<Blob> {
  try {
    const response = await apiClient.get<ArrayBuffer>(
      `/api/v1/admin/users/${encodeURIComponent(userId)}/kyc-documents/${encodeURIComponent(documentId)}`,
      { responseType: "arraybuffer" }
    )
    const contentType =
      typeof response.headers?.["content-type"] === "string"
        ? response.headers["content-type"]
        : undefined
    return toBlob(response.data, contentType)
  } catch (error) {
    return decodeBinaryError(error)
  }
}

const kycDocumentErrorMessages: Record<string, string> = {
  PROFILE_VERIFIED:
    "Hồ sơ đã được duyệt nên không thể thêm hoặc xoá giấy tờ.",
  KYC_DOCUMENT_LIMIT_REACHED:
    "Đã đủ 10 giấy tờ. Xoá bớt một giấy tờ trước khi tải thêm.",
  KYC_DOCUMENTS_MISSING:
    "Cần ít nhất một giấy phép kinh doanh đã kiểm tra xong (Sẵn sàng).",
  FILE_NOT_READY:
    "Tệp đang được kiểm tra virus. Vui lòng thử lại sau ít phút.",
  FILE_REJECTED:
    "Tệp không qua kiểm tra virus. Vui lòng xoá và tải tệp khác.",
  LEGAL_HOLD:
    "Giấy tờ đang bị phong toả theo yêu cầu pháp lý nên chưa thể xoá.",
  FILE_TOO_LARGE: "Tệp lớn hơn 10 MB. Vui lòng chọn tệp nhỏ hơn.",
  FILE_SERVICE_UNAVAILABLE:
    "Kho lưu tệp tạm thời không khả dụng. Vui lòng thử lại sau.",
  VALIDATION_FAILED:
    "Tệp hoặc loại giấy tờ chưa hợp lệ. Chỉ nhận PDF, JPG, PNG.",
  VALIDATION_ERROR:
    "Tệp hoặc loại giấy tờ chưa hợp lệ. Chỉ nhận PDF, JPG, PNG.",
}

export function kycDocumentErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)
  if (Object.hasOwn(kycDocumentErrorMessages, parsed.code)) {
    return kycDocumentErrorMessages[parsed.code] ?? "Yêu cầu không thành công."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403)
    return "Tài khoản này không có quyền với giấy tờ KYC."
  if (parsed.status === 404)
    return "Không tìm thấy giấy tờ. Danh sách đã được tải lại."
  if (parsed.status === 409)
    return "Thông tin vừa thay đổi, đã cập nhật."
  if (parsed.status === 413)
    return "Tệp lớn hơn 10 MB. Vui lòng chọn tệp nhỏ hơn."
  if (parsed.status === 400)
    return (
      parsed.message ||
      "Tệp hoặc loại giấy tờ chưa hợp lệ. Chỉ nhận PDF, JPG, PNG."
    )
  if (parsed.status >= 500)
    return "Kho lưu tệp tạm thời không khả dụng. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message
}

export function kycDocumentFileName(doc: KycDocument): string {
  const trimmed = doc.fileName?.trim()
  if (trimmed) return trimmed
  const typeSlug = doc.type.toLowerCase().replaceAll("_", "-")
  return `${typeSlug}-${doc.documentId}${CONTENT_TYPE_EXT[doc.contentType]}`
}
