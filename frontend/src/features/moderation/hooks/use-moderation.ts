import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  approveCategory,
  archiveCategory,
  assignCategoryCommodity,
  listCategoriesForReview,
  rejectCategory,
  renameCategory,
  unarchiveCategory,
  type CategoryReviewFilter,
} from "../api/categories"
import {
  searchListingsForStaff,
  suspendListing,
  unsuspendListing,
  type StaffListingsFilter,
} from "../api/listings"

export const moderationKeys = {
  categories: (filter: CategoryReviewFilter) =>
    ["moderation", "categories", filter] as const,
  categoriesAll: ["moderation", "categories"] as const,
  listings: (filter: StaffListingsFilter) =>
    ["moderation", "listings", filter] as const,
  listingsAll: ["moderation", "listings"] as const,
}

export function useCategoriesForReview(filter: CategoryReviewFilter) {
  return useQuery({
    queryKey: moderationKeys.categories(filter),
    queryFn: ({ signal }) => listCategoriesForReview(filter, signal),
  })
}

export function useCategoryMutations() {
  const queryClient = useQueryClient()
  const invalidate = () =>
    queryClient.invalidateQueries({ queryKey: moderationKeys.categoriesAll })

  return {
    approve: useMutation({
      mutationFn: (categoryId: string) => approveCategory(categoryId),
      onSuccess: () => void invalidate(),
    }),
    reject: useMutation({
      mutationFn: ({
        categoryId,
        reason,
      }: {
        categoryId: string
        reason: string
      }) => rejectCategory(categoryId, reason),
      onSuccess: () => void invalidate(),
    }),
    assignCommodity: useMutation({
      mutationFn: (categoryId: string) => assignCategoryCommodity(categoryId),
      onSuccess: () => void invalidate(),
    }),
    rename: useMutation({
      mutationFn: ({
        categoryId,
        name,
      }: {
        categoryId: string
        name: string
      }) => renameCategory(categoryId, name),
      onSuccess: () => void invalidate(),
    }),
    archive: useMutation({
      mutationFn: (categoryId: string) => archiveCategory(categoryId),
      onSuccess: () => void invalidate(),
    }),
    unarchive: useMutation({
      mutationFn: (categoryId: string) => unarchiveCategory(categoryId),
      onSuccess: () => void invalidate(),
    }),
  }
}

export function useStaffListings(filter: StaffListingsFilter) {
  return useQuery({
    queryKey: moderationKeys.listings(filter),
    queryFn: ({ signal }) => searchListingsForStaff(filter, signal),
  })
}

export function useListingModerationMutations() {
  const queryClient = useQueryClient()
  const invalidate = () =>
    queryClient.invalidateQueries({ queryKey: moderationKeys.listingsAll })

  return {
    suspend: useMutation({
      mutationFn: ({
        listingId,
        reason,
        idempotencyKey,
      }: {
        listingId: string
        reason: string
        idempotencyKey: string
      }) => suspendListing(listingId, reason, idempotencyKey),
      onSuccess: () => void invalidate(),
    }),
    unsuspend: useMutation({
      mutationFn: ({
        listingId,
        reason,
        idempotencyKey,
      }: {
        listingId: string
        reason: string
        idempotencyKey: string
      }) => unsuspendListing(listingId, reason, idempotencyKey),
      onSuccess: () => void invalidate(),
    }),
  }
}
