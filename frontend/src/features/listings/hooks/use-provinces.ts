import { useQuery } from "@tanstack/react-query"
import { listProvinces } from "../api/provinces"

export const provinceKeys = {
  all: ["reference", "provinces"] as const,
}

export function useProvinces() {
  return useQuery({
    queryKey: provinceKeys.all,
    queryFn: ({ signal }) => listProvinces(signal),
    staleTime: Infinity,
    gcTime: Infinity,
    retry: false,
  })
}
