import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"

export const systemLockActionSchema = z.enum(["LOCKED", "UNLOCKED"])
export type SystemLockAction = z.infer<typeof systemLockActionSchema>

export const systemLockHistoryEntrySchema = z.object({
  action: systemLockActionSchema,
  reason: z.string(),
  verifierOrgId: z.string(),
  occurredAt: z.string().min(1),
})
export type SystemLockHistoryEntry = z.infer<
  typeof systemLockHistoryEntrySchema
>

export const systemLockStatusSchema = z.object({
  locked: z.boolean(),
  since: z.string().nullable().optional(),
  history: z.array(systemLockHistoryEntrySchema).max(100),
})
export type SystemLockStatus = z.infer<typeof systemLockStatusSchema>

export async function getSystemLockStatus(
  signal?: AbortSignal
): Promise<SystemLockStatus> {
  const { data } = await apiClient.get("/api/v1/admin/security/locks", {
    signal,
  })
  const parsed = systemLockStatusSchema.parse(data)
  return {
    locked: parsed.locked,
    since: parsed.since ?? null,
    history: [...parsed.history].sort(
      (a, b) => Date.parse(b.occurredAt) - Date.parse(a.occurredAt)
    ),
  }
}

export function systemLockError(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.status === 403) {
    return "Bạn không có quyền xem trạng thái khoá khẩn cấp."
  }
  if (parsed.status === 401) {
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  }
  return "Không tải được trạng thái khoá khẩn cấp. Vui lòng thử lại."
}
