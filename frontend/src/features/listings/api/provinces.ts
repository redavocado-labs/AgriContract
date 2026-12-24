import { z } from "zod"
import { readPublicCatalog } from "./public-catalog"

export const provinceRowSchema = z.object({
  code: z.string().min(1),
  name: z.string().min(1),
})
export type ProvinceRow = z.infer<typeof provinceRowSchema>

const provinceListSchema = z.array(provinceRowSchema)

export async function listProvinces(
  signal?: AbortSignal
): Promise<ProvinceRow[]> {
  const data = await readPublicCatalog("/api/v1/reference/provinces", signal)
  return provinceListSchema.parse(data)
}

export function provinceNameByCode(
  provinces: readonly ProvinceRow[] | undefined,
  code: string | null | undefined
): string {
  if (!code) return "Chưa khai báo"
  const found = provinces?.find((item) => item.code === code)
  return found ? found.name : code
}
