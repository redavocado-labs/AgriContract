import { useQuery } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { getEscrowEffectiveness, getForceMajeureTrends, getTerminationReport } from "../api/analytics"

function useAdminEnabled() {
  const { authenticated, status, userId, roles } = useAuthStore()
  return authenticated && status === "ready" && Boolean(userId) && roles.includes("ADMIN")
}

export function useTerminationReport(year: number | null) {
  const enabled = useAdminEnabled() && year !== null
  return useQuery({
    queryKey: ["analytics-terminations", year],
    queryFn: ({ signal }) => getTerminationReport(year!, signal),
    enabled,
    retry: false,
  })
}

export function useEscrowEffectiveness(month: string | null) {
  const enabled = useAdminEnabled() && month !== null
  return useQuery({
    queryKey: ["analytics-escrow-effectiveness", month],
    queryFn: ({ signal }) => getEscrowEffectiveness(month!, signal),
    enabled,
    retry: false,
  })
}

export function useForceMajeureTrends(year: number | null) {
  const enabled = useAdminEnabled() && year !== null
  return useQuery({
    queryKey: ["analytics-force-majeure", year],
    queryFn: ({ signal }) => getForceMajeureTrends(year!, signal),
    enabled,
    retry: false,
  })
}
