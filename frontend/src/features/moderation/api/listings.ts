import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const staffListingRowSchema = z.object({
  listingId: z.string().min(1),
  productName: z.string(),
  sellerId: z.string().min(1),
  sellerOrgName: z.string().nullable(),
  status: z.string().min(1),
  suspended: z.boolean(),
  createdAt: z.string().min(1),
})
export type StaffListingRow = z.infer<typeof staffListingRowSchema>

export const staffListingPageSchema = z.object({
  content: z.array(staffListingRowSchema),
  page: z.number().int().min(0),
  size: z.number().int().min(1),
  totalElements: z.number().int().min(0),
  totalPages: z.number().int().min(0),
})
export type StaffListingPage = z.infer<typeof staffListingPageSchema>

export interface StaffListingsFilter {
  q?: string
  status?: string
  suspended?: boolean
  page?: number
  size?: number
}

export async function searchListingsForStaff(
  filter: StaffListingsFilter = {},
  signal?: AbortSignal
): Promise<StaffListingPage> {
  const trimmedQ = filter.q?.trim()
  const { data } = await apiClient.get("/api/v1/admin/listings", {
    params: {
      ...(trimmedQ ? { q: trimmedQ.slice(0, 100) } : {}),
      ...(filter.status ? { status: filter.status } : {}),
      ...(typeof filter.suspended === "boolean"
        ? { suspended: filter.suspended }
        : {}),
      page: filter.page ?? 0,
      size: filter.size ?? 20,
    },
    signal,
  })
  return staffListingPageSchema.parse(data)
}

export async function suspendListing(
  listingId: string,
  reason: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/listings/${encodeURIComponent(listingId)}/suspend`,
    { reason: reason.trim() },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function unsuspendListing(
  listingId: string,
  reason: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.post(
    `/api/v1/admin/listings/${encodeURIComponent(listingId)}/unsuspend`,
    { reason: reason.trim() },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export function listingModerationError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.status === 409) {
    return "Tin bán vừa thay đổi, đã cập nhật."
  }
  if (parsed.status === 503) {
    return "Chưa gửi được thông báo tới người bán. Vui lòng thử lại sau."
  }
  if (parsed.status === 400) {
    return "Lý do không hợp lệ. Vui lòng nhập từ 1 đến 500 ký tự."
  }
  if (parsed.status === 403) {
    return "Chỉ nhân viên vận hành được phép kiểm duyệt tin bán."
  }
  if (parsed.status === 404) {
    return "Không tìm thấy tin bán này."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Không thực hiện được thao tác kiểm duyệt. Vui lòng thử lại."
}
