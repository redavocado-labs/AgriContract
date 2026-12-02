import { apiClient } from "@/shared/api/client"

/**
 * TODO(api): user-registration-analytics
 * Planned endpoint (not yet in golden-flow-api.yaml / supplementary-services-api.yaml).
 * Served by MSW handler in src/mocks/handlers/planned.ts when VITE_MOCK_API=planned|bf04.
 */
export interface UserGrowthMonth {
  month: string
  buyers: number
  sellers: number
  verifiedKyc: number
}

export interface UserGrowthReport {
  year: number
  byMonth: UserGrowthMonth[]
}

export async function fetchUserGrowthReport(
  year: number,
  signal?: AbortSignal
): Promise<UserGrowthReport> {
  const { data } = await apiClient.get<UserGrowthReport>(
    "/api/v1/analytics/user-growth",
    { params: { year }, signal }
  )
  return data
}
