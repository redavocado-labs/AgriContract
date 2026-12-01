/**
 * TODO(api): user-registration-analytics
 * Planned endpoint (not yet in golden-flow-api.yaml / supplementary-services-api.yaml).
 * Replace this fixture reader with GET /api/v1/analytics/user-growth?year=YYYY once BE ships it.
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

const PLANNED_USER_GROWTH: UserGrowthMonth[] = [
  { month: "07/2026", buyers: 14, sellers: 22, verifiedKyc: 31 },
  { month: "08/2026", buyers: 19, sellers: 28, verifiedKyc: 40 },
  { month: "09/2026", buyers: 24, sellers: 35, verifiedKyc: 51 },
  { month: "10/2026", buyers: 31, sellers: 42, verifiedKyc: 64 },
  { month: "11/2026", buyers: 38, sellers: 49, verifiedKyc: 76 },
  { month: "12/2026", buyers: 46, sellers: 58, verifiedKyc: 92 },
]

export function getPlannedUserGrowthReport(year: number): UserGrowthReport {
  return {
    year,
    byMonth: PLANNED_USER_GROWTH.map((item) => ({
      ...item,
      month: `${item.month.slice(0, 2)}/${year}`,
    })),
  }
}
