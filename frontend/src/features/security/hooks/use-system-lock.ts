import { useQuery } from "@tanstack/react-query"
import { getSystemLockStatus } from "../api/system-lock"

export const systemLockKeys = {
  all: ["admin", "security", "locks"] as const,
}

export function useSystemLockStatus() {
  return useQuery({
    queryKey: systemLockKeys.all,
    queryFn: ({ signal }) => getSystemLockStatus(signal),
    refetchOnWindowFocus: true,
    refetchInterval: 60_000,
    refetchIntervalInBackground: false,
  })
}
