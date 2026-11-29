import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  createLevel2Organisation,
  listLevel2Organisations,
  updateLevel2Organisation,
  type CreateLevel2OrganisationInput,
  type UpdateLevel2OrganisationInput,
} from "../api/allowlist"

export const LEVEL2_ORGANISATIONS_QUERY_KEY = ["level2-organisations"] as const

export function useLevel2Organisations(enabled = true) {
  return useQuery({
    queryKey: LEVEL2_ORGANISATIONS_QUERY_KEY,
    queryFn: ({ signal }) => listLevel2Organisations(signal),
    enabled,
    retry: false,
  })
}

export function useCreateLevel2Organisation() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      input,
      idempotencyKey,
    }: {
      input: CreateLevel2OrganisationInput
      idempotencyKey: string
    }) => createLevel2Organisation(input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: LEVEL2_ORGANISATIONS_QUERY_KEY })
    },
  })
}

export function useUpdateLevel2Organisation() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      organisationId,
      input,
      idempotencyKey,
    }: {
      organisationId: string
      input: UpdateLevel2OrganisationInput
      idempotencyKey: string
    }) => updateLevel2Organisation(organisationId, input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: LEVEL2_ORGANISATIONS_QUERY_KEY })
    },
  })
}
