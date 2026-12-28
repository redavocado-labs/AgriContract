import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useToast } from "@/shared/ui/toast"
import {
  listSavedListings,
  savedListingError,
  saveListing,
  unsaveListing,
  type SavedListingsPage,
} from "../api/saved-listings"

export const savedListingKeys = {
  all: ["listings", "saved"] as const,
  ids: (userId: string | undefined) =>
    ["listings", "saved", "ids", userId] as const,
  page: (userId: string | undefined, page: number) =>
    ["listings", "saved", "page", userId, page] as const,
}

export function useCanSaveListings(): boolean {
  const authenticated = useAuthStore((state) => state.authenticated)
  const roles = useAuthStore((state) => state.roles)
  return authenticated && roles.includes("BUYER")
}

export function useSavedListingIds() {
  const userId = useAuthStore((state) => state.userId)
  const canSave = useCanSaveListings()

  const query = useQuery({
    queryKey: savedListingKeys.ids(userId),
    queryFn: async ({ signal }) => {
      const ids: string[] = []
      let totalPages = 1
      for (let page = 0; page < totalPages; page += 1) {
        const result = await listSavedListings(page, 100, signal)
        ids.push(...result.content.map((item) => item.listingId))
        totalPages = result.totalPages
      }
      return ids
    },
    enabled: canSave && Boolean(userId),
    retry: false,
  })

  return {
    ...query,
    savedIds: new Set(query.data ?? []),
  }
}

export function useSavedListingsPage(page: number) {
  const userId = useAuthStore((state) => state.userId)
  const canSave = useCanSaveListings()

  return useQuery({
    queryKey: savedListingKeys.page(userId, page),
    queryFn: ({ signal }) => listSavedListings(page, 20, signal),
    enabled: canSave && Boolean(userId),
    retry: false,
  })
}

export function useToggleSaveListing() {
  const userId = useAuthStore((state) => state.userId)
  const queryClient = useQueryClient()
  const toast = useToast()

  return useMutation({
    mutationFn: async ({
      listingId,
      currentlySaved,
    }: {
      listingId: string
      currentlySaved: boolean
    }) => {
      const key = newIdempotencyKey()
      if (currentlySaved) {
        await unsaveListing(listingId, key)
      } else {
        await saveListing(listingId, key)
      }
    },
    onMutate: async ({ listingId, currentlySaved }) => {
      const idsKey = savedListingKeys.ids(userId)
      await queryClient.cancelQueries({ queryKey: savedListingKeys.all })
      const previousIds = queryClient.getQueryData<string[]>(idsKey)
      const previousPages = queryClient.getQueriesData<SavedListingsPage>({
        queryKey: ["listings", "saved", "page", userId],
      })

      queryClient.setQueryData<string[]>(idsKey, (current = []) => {
        if (currentlySaved) {
          return current.filter((id) => id !== listingId)
        }
        return current.includes(listingId) ? current : [listingId, ...current]
      })

      if (currentlySaved) {
        for (const [key, data] of previousPages) {
          if (!data) continue
          queryClient.setQueryData<SavedListingsPage>(key, {
            ...data,
            content: data.content.filter((item) => item.listingId !== listingId),
            totalElements: Math.max(0, data.totalElements - 1),
          })
        }
      }

      return { previousIds, previousPages }
    },
    onError: (error, _variables, context) => {
      const idsKey = savedListingKeys.ids(userId)
      if (context?.previousIds !== undefined) {
        queryClient.setQueryData(idsKey, context.previousIds)
      }
      if (context?.previousPages) {
        for (const [key, data] of context.previousPages) {
          queryClient.setQueryData(key, data)
        }
      }
      toast.add({
        title: savedListingError(error),
        type: "error",
      })
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: savedListingKeys.all })
    },
  })
}
