import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const categoryStatusSchema = z.enum([
  "PENDING",
  "APPROVED",
  "REJECTED",
  "ARCHIVED",
])
export type CategoryStatus = z.infer<typeof categoryStatusSchema>

export const categoryDetailSchema = z.object({
  categoryId: z.string().min(1),
  name: z.string().min(1),
  status: categoryStatusSchema,
  rejectionReason: z.string().nullable(),
  proposedBy: z.string().nullable(),
  proposedByOrgName: z.string().nullable().optional(),
  commodity: z.enum(["COFFEE"]).nullable(),
  createdAt: z.string().optional(),
  productCount: z.number().int().min(0).optional(),
})
export type CategoryDetail = z.infer<typeof categoryDetailSchema>

export const categoryPageSchema = z.object({
  content: z.array(categoryDetailSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type CategoryPage = z.infer<typeof categoryPageSchema>

export interface CategoryReviewFilter {
  status?: CategoryStatus
  q?: string
  page?: number
  size?: number
}

export async function listCategoriesForReview(
  filter: CategoryReviewFilter = {},
  signal?: AbortSignal
): Promise<CategoryPage> {
  const trimmedQ = filter.q?.trim()
  const { data } = await apiClient.get("/api/v1/admin/categories", {
    params: {
      ...(filter.status ? { status: filter.status } : {}),
      ...(trimmedQ ? { q: trimmedQ.slice(0, 100) } : {}),
      page: filter.page ?? 0,
      size: filter.size ?? 20,
    },
    signal,
  })
  return categoryPageSchema.parse(data)
}

export async function approveCategory(
  categoryId: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.put(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}/approve`,
    { commodity: "COFFEE" }
  )
  return categoryDetailSchema.parse(data)
}

export async function rejectCategory(
  categoryId: string,
  reason: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.put(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}/reject`,
    { reason: reason.trim() }
  )
  return categoryDetailSchema.parse(data)
}

export async function assignCategoryCommodity(
  categoryId: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.put(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}/commodity`,
    { commodity: "COFFEE" }
  )
  return categoryDetailSchema.parse(data)
}

export async function renameCategory(
  categoryId: string,
  name: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.put(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}`,
    { name: name.trim() }
  )
  return categoryDetailSchema.parse(data)
}

export async function archiveCategory(
  categoryId: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.post(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}/archive`
  )
  return categoryDetailSchema.parse(data)
}

export async function unarchiveCategory(
  categoryId: string
): Promise<CategoryDetail> {
  const { data } = await apiClient.post(
    `/api/v1/admin/categories/${encodeURIComponent(categoryId)}/unarchive`
  )
  return categoryDetailSchema.parse(data)
}

export function categoryModerationError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.code === "DUPLICATE_CATEGORY") {
    return "Đã có danh mục trùng tên, kể cả danh mục đã lưu trữ."
  }
  if (parsed.status === 409) {
    return "Trạng thái danh mục vừa thay đổi, đã cập nhật lại danh sách."
  }
  if (parsed.status === 400) {
    return "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại."
  }
  if (parsed.status === 403) {
    return "Chỉ nhân viên vận hành được phép quản lý danh mục."
  }
  if (parsed.status === 404) {
    return "Không tìm thấy danh mục này."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Không xử lý được yêu cầu danh mục. Vui lòng thử lại."
}
