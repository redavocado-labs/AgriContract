import { z } from "zod"
import { apiClient } from "@/shared/api/client"

export const lookupSourceEnum = z.enum([
  "BOA_VIAS",
  "IAF_CERTSEARCH",
  "ILAC",
])
export type LookupSource = z.infer<typeof lookupSourceEnum>

export const level2OrganisationSchema = z.object({
  organisationId: z.string().min(1),
  name: z.string().min(1),
  active: z.boolean(),
  requestEmail: z.string().nullable(),
  certificateNumber: z.string().nullable(),
  lookupSource: lookupSourceEnum.nullable(),
  note: z.string().nullable(),
  addedAt: z.string().min(1),
})
export type Level2Organisation = z.infer<typeof level2OrganisationSchema>

export interface CreateLevel2OrganisationInput {
  name: string
  requestEmail: string
  certificateNumber: string
  lookupSource: LookupSource
  note?: string
}

export interface UpdateLevel2OrganisationInput {
  requestEmail?: string
  certificateNumber?: string
  lookupSource?: LookupSource
  note?: string | null
  active?: boolean
}

export async function listLevel2Organisations(
  signal?: AbortSignal
): Promise<Level2Organisation[]> {
  const { data } = await apiClient.get<unknown>(
    "/api/v1/inspections/level2-organisations",
    { signal }
  )
  return z.array(level2OrganisationSchema).parse(data)
}

export async function createLevel2Organisation(
  input: CreateLevel2OrganisationInput,
  idempotencyKey: string
): Promise<Level2Organisation> {
  const trimmedNote = input.note?.trim()
  const payload = {
    name: input.name.trim(),
    requestEmail: input.requestEmail.trim(),
    certificateNumber: input.certificateNumber.trim(),
    lookupSource: input.lookupSource,
    ...(trimmedNote ? { note: trimmedNote } : {}),
  }
  const { data } = await apiClient.post<unknown>(
    "/api/v1/inspections/level2-organisations",
    payload,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return level2OrganisationSchema.parse(data)
}

export async function updateLevel2Organisation(
  organisationId: string,
  input: UpdateLevel2OrganisationInput,
  idempotencyKey: string
): Promise<Level2Organisation> {
  const payload: UpdateLevel2OrganisationInput = {
    ...(input.requestEmail !== undefined
      ? { requestEmail: input.requestEmail.trim() }
      : {}),
    ...(input.certificateNumber !== undefined
      ? { certificateNumber: input.certificateNumber.trim() }
      : {}),
    ...(input.lookupSource !== undefined
      ? { lookupSource: input.lookupSource }
      : {}),
    ...(input.note !== undefined
      ? { note: input.note === null ? null : input.note.trim() || null }
      : {}),
    ...(input.active !== undefined ? { active: input.active } : {}),
  }
  const { data } = await apiClient.patch<unknown>(
    `/api/v1/inspections/level2-organisations/${encodeURIComponent(organisationId)}`,
    payload,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return level2OrganisationSchema.parse(data)
}
