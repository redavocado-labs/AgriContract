import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { organizationProfileKey } from "@/features/organization"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  deleteMyKycDocument,
  listKycDocumentsForReview,
  listMyKycDocuments,
  resubmitMyKyc,
  uploadMyKycDocument,
  type KycDocument,
  type KycDocumentType,
} from "../api/kyc-documents"

export const myKycDocumentsKey = ["my-kyc-documents"] as const
export const kycReviewDocumentsKey = (userId: string | null) =>
  ["kyc-review-documents", userId] as const

const POLL_INTERVAL_MS = 5000

function hasProcessingDocument(documents: KycDocument[] | undefined): boolean {
  return Boolean(documents?.some((doc) => doc.status === "PROCESSING"))
}

export function useMyKycDocuments(enabled = true) {
  return useQuery({
    queryKey: myKycDocumentsKey,
    queryFn: ({ signal }) => listMyKycDocuments(signal),
    enabled,
    refetchInterval: (query) =>
      hasProcessingDocument(query.state.data) ? POLL_INTERVAL_MS : false,
  })
}

export function useUploadMyKycDocument() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      file,
      type,
      idempotencyKey,
    }: {
      file: File
      type: KycDocumentType
      idempotencyKey: string
    }) => uploadMyKycDocument(file, type, idempotencyKey),
    onSuccess: () => {
      const { userId } = useAuthStore.getState()
      void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
      void cache.invalidateQueries({ queryKey: organizationProfileKey(userId) })
    },
    onError: (error) => {
      if (parseApiError(error).status === 409) {
        const { userId } = useAuthStore.getState()
        void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
        void cache.invalidateQueries({
          queryKey: organizationProfileKey(userId),
        })
      }
    },
    retry: false,
  })
}

export function useDeleteMyKycDocument() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: (documentId: string) => deleteMyKycDocument(documentId),
    onSuccess: () => {
      const { userId } = useAuthStore.getState()
      void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
      void cache.invalidateQueries({ queryKey: organizationProfileKey(userId) })
    },
    onError: (error) => {
      if (parseApiError(error).status === 409) {
        const { userId } = useAuthStore.getState()
        void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
        void cache.invalidateQueries({
          queryKey: organizationProfileKey(userId),
        })
      }
    },
    retry: false,
  })
}

export function useResubmitMyKyc() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: (idempotencyKey: string) => resubmitMyKyc(idempotencyKey),
    onSuccess: () => {
      const { userId } = useAuthStore.getState()
      void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
      void cache.invalidateQueries({ queryKey: organizationProfileKey(userId) })
    },
    onError: (error) => {
      if (parseApiError(error).status === 409) {
        const { userId } = useAuthStore.getState()
        void cache.invalidateQueries({ queryKey: myKycDocumentsKey })
        void cache.invalidateQueries({
          queryKey: organizationProfileKey(userId),
        })
      }
    },
    retry: false,
  })
}

export function useKycDocumentsForReview(userId: string | null) {
  return useQuery({
    queryKey: kycReviewDocumentsKey(userId),
    queryFn: ({ signal }) => listKycDocumentsForReview(userId!, signal),
    enabled: Boolean(userId),
    refetchInterval: (query) =>
      hasProcessingDocument(query.state.data) ? POLL_INTERVAL_MS : false,
  })
}
