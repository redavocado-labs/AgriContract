import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { marketplacePageSchema, type MarketplaceListing } from "./listings"
import { readPublicCatalog } from "./public-catalog"

export const listingSuggestionSchema = z.object({
  text: z.string().min(1),
  kind: z.enum(["PRODUCT", "REGION", "SELLER"]),
})
export type ListingSuggestion = z.infer<typeof listingSuggestionSchema>

const suggestionsSchema = z.array(listingSuggestionSchema).max(10)

export const MIN_SUGGESTION_QUERY_LENGTH = 2

export async function suggestListings(
  q: string,
  signal?: AbortSignal
): Promise<ListingSuggestion[]> {
  const trimmed = q.trim().slice(0, 50)
  if (trimmed.length < MIN_SUGGESTION_QUERY_LENGTH) {
    return []
  }
  const data = await readPublicCatalog("/api/v1/listings/suggestions", signal, {
    q: trimmed,
  })
  return suggestionsSchema.parse(data).filter((item) => item.kind !== "SELLER")
}

export interface SavedListingsPage {
  content: MarketplaceListing[]
  page: number
  totalPages: number
  totalElements: number
}

export async function listSavedListings(
  page = 0,
  size = 20,
  signal?: AbortSignal
): Promise<SavedListingsPage> {
  const { data } = await apiClient.get("/api/v1/listings/saved", {
    params: { page, size },
    signal,
  })
  return marketplacePageSchema.parse(data)
}

export async function saveListing(
  listingId: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.put(
    `/api/v1/listings/${encodeURIComponent(listingId)}/saved`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export async function unsaveListing(
  listingId: string,
  idempotencyKey: string
): Promise<void> {
  await apiClient.delete(
    `/api/v1/listings/${encodeURIComponent(listingId)}/saved`,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
}

export function savedListingError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.status === 403) {
    return "Chỉ bên mua mới có thể lưu tin bán."
  }
  if (parsed.status === 404) {
    return "Tin bán không còn tồn tại hoặc đã bị ẩn."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Chưa cập nhật được trạng thái lưu tin. Vui lòng thử lại."
}
