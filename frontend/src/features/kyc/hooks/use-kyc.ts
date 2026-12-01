import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  getKycProfile,
  listKycUsers,
  rejectKycUser,
  verifyKycUser,
  type VerificationStatus,
} from "../api/kyc"

export function useKycQueue(status: VerificationStatus, page: number) {
  return useQuery({
    queryKey: ["kyc-queue", status, page],
    queryFn: ({ signal }) => listKycUsers(status, page, 20, signal),
  })
}

export function useKycProfile(userId: string | null) {
  return useQuery({
    queryKey: ["kyc-profile", userId],
    queryFn: ({ signal }) => getKycProfile(userId!, signal),
    enabled: Boolean(userId),
  })
}

export function useVerifyKycUser() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      userId,
      authorizationExpiresAt,
    }: {
      userId: string
      authorizationExpiresAt: string | null
    }) => verifyKycUser(userId, authorizationExpiresAt),
    onSuccess: (_result, variables) => {
      void cache.invalidateQueries({ queryKey: ["kyc-queue"] })
      void cache.invalidateQueries({
        queryKey: ["kyc-profile", variables.userId],
      })
    },
  })
}

export function useRejectKycUser() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, reason }: { userId: string; reason: string }) =>
      rejectKycUser(userId, reason),
    onSuccess: (_result, variables) => {
      void cache.invalidateQueries({ queryKey: ["kyc-queue"] })
      void cache.invalidateQueries({
        queryKey: ["kyc-profile", variables.userId],
      })
    },
  })
}
