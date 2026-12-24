import axios from "axios"
import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { categoryResponseSchema, type CategoryResponse } from "./catalog"

export async function closeListing(
  listingId: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/listings/${encodeURIComponent(listingId)}/close`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function reopenListing(
  listingId: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/listings/${encodeURIComponent(listingId)}/reopen`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export function listingStateError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.code === "LISTING_STATE_CONFLICT" || parsed.status === 409) {
    return "Trạng thái tin bán vừa thay đổi hoặc không còn đủ khối lượng để thực hiện. Danh sách đã được cập nhật."
  }
  if (parsed.status === 403) {
    return "Bạn không có quyền thay đổi trạng thái tin bán này."
  }
  if (parsed.status === 404) {
    return "Không tìm thấy tin bán này."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Chưa cập nhật được trạng thái tin bán. Vui lòng thử lại."
}

export async function listMyCategoryProposals(
  signal?: AbortSignal
): Promise<CategoryResponse[]> {
  const { data } = await apiClient.get<unknown>("/api/v1/categories/mine", {
    signal,
  })
  return z.array(categoryResponseSchema).parse(data)
}

export const plotFileRowSchema = z.object({
  fileId: z.string().min(1),
  kind: z.enum(["CADASTRAL_EXTRACT", "FIELD_PHOTO"]),
  contentType: z.enum(["image/jpeg", "image/png", "application/pdf"]),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
  uploadedAt: z.string().min(1),
})
export type PlotFileRow = z.infer<typeof plotFileRowSchema>

export async function listMyPlotFiles(
  registryEntryId: string,
  signal?: AbortSignal
): Promise<PlotFileRow[]> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}/files`,
    { signal }
  )
  return z.array(plotFileRowSchema).parse(data)
}

function decodeArrayBufferError(error: unknown): unknown {
  if (axios.isAxiosError(error) && error.response?.data != null) {
    const raw: unknown = error.response.data
    const isCrossRealmArrayBuffer =
      raw instanceof ArrayBuffer ||
      Object.prototype.toString.call(raw) === "[object ArrayBuffer]"
    const bytes = isCrossRealmArrayBuffer
      ? new Uint8Array(raw as ArrayBuffer)
      : ArrayBuffer.isView(raw)
        ? new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength)
        : null
    if (bytes) {
      try {
        const text = new TextDecoder("utf-8").decode(bytes)
        error.response.data = JSON.parse(text)
      } catch {
        // Keep original response when payload is not JSON
      }
    }
  }
  return error
}

function parseFilename(
  disposition: string | undefined,
  fallback: string
): string {
  if (!disposition) return fallback
  const match = /filename\*?=(?:UTF-8'')?"?([^";\n]+)"?/i.exec(disposition)
  if (!match?.[1]) return fallback
  try {
    return decodeURIComponent(match[1])
  } catch {
    return match[1]
  }
}

export async function downloadMyPlotFile(
  registryEntryId: string,
  fileId: string,
  fallbackName = `ho-so-lo-dat-${fileId.slice(0, 8)}`
): Promise<void> {
  try {
    const response = await apiClient.get(
      `/api/v1/plots/${encodeURIComponent(registryEntryId)}/files/${encodeURIComponent(fileId)}`,
      { responseType: "arraybuffer" }
    )
    const contentType =
      (response.headers?.["content-type"] as string | undefined) ??
      "application/octet-stream"
    const filename = parseFilename(
      response.headers?.["content-disposition"] as string | undefined,
      fallbackName
    )
    const blob =
      response.data instanceof Blob
        ? response.data
        : new Blob([response.data], { type: contentType })
    const url = URL.createObjectURL(blob)
    const link = document.createElement("a")
    link.href = url
    link.download = filename
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
  } catch (error) {
    throw decodeArrayBufferError(error)
  }
}

export function plotFileDownloadError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.code === "FILE_NOT_READY") {
    return "Tệp đang được kiểm tra an toàn."
  }
  if (parsed.code === "FILE_REJECTED") {
    return "Tệp không qua kiểm tra an toàn."
  }
  if (parsed.status === 503) {
    return "Hệ thống lưu trữ tệp tạm bận. Vui lòng thử lại."
  }
  if (parsed.status === 403) {
    return "Bạn không có quyền tải tệp của lô đất này."
  }
  if (parsed.status === 404) {
    return "Không tìm thấy tệp của lô đất này."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Không tải được tệp lô đất. Vui lòng thử lại."
}

export const plotImportPreviewItemSchema = z.object({
  placemark: z.string(),
  ok: z.boolean(),
  reason: z.string().nullable(),
  geoJson: z.record(z.string(), z.unknown()).nullable(),
  areaHectares: z.number().nullable(),
})
export type PlotImportPreviewItem = z.infer<typeof plotImportPreviewItemSchema>

export const plotImportPreviewSchema = z.object({
  plots: z.array(plotImportPreviewItemSchema),
})
export type PlotImportPreview = z.infer<typeof plotImportPreviewSchema>

export async function previewPlotImport(
  declaredProvince: string,
  kmlContent: string
): Promise<PlotImportPreview> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/plots/import-preview",
    kmlContent,
    {
      params: { declaredProvince },
      headers: {
        "Content-Type": "application/vnd.google-earth.kml+xml",
      },
    }
  )
  return plotImportPreviewSchema.parse(data)
}
