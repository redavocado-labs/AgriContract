import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  addPlotManually,
  createProduct,
  createSellerListing,
  importPlotsKml,
  listApprovedCategories,
  listMyPlots,
  listSellerListings,
  proposeCategory,
  updateSellerListing,
  type AddPlotManuallyInput,
  type CreateOrUpdateListingInput,
  type CreateProductInput,
} from "../api/catalog"
import type { ProvinceCode } from "../lib/provinces"

export function useMyPlots(page: number) {
  return useQuery({
    queryKey: ["seller-plots", page],
    queryFn: ({ signal }) => listMyPlots(page, 20, signal),
  })
}

export function useAddPlotManually() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      input,
      idempotencyKey,
    }: {
      input: AddPlotManuallyInput
      idempotencyKey: string
    }) => addPlotManually(input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useImportPlotsKml() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      declaredProvince,
      kmlContent,
      idempotencyKey,
    }: {
      declaredProvince: ProvinceCode
      kmlContent: string
      idempotencyKey: string
    }) => importPlotsKml(declaredProvince, kmlContent, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useApprovedCategories() {
  return useQuery({
    queryKey: ["approved-categories"],
    queryFn: ({ signal }) => listApprovedCategories(signal),
  })
}

export function useProposeCategory() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => proposeCategory(name),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["approved-categories"] })
    },
  })
}

export function useCreateProduct() {
  return useMutation({
    mutationFn: (input: CreateProductInput) => createProduct(input),
  })
}

export function useSellerListings(page: number) {
  return useQuery({
    queryKey: ["seller-listings", page],
    queryFn: ({ signal }) => listSellerListings(page, 20, signal),
  })
}

export function useCreateSellerListing() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      input,
      idempotencyKey,
    }: {
      input: CreateOrUpdateListingInput
      idempotencyKey: string
    }) => createSellerListing(input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-listings"] })
    },
  })
}

export function useUpdateSellerListing() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      listingId,
      input,
      idempotencyKey,
    }: {
      listingId: string
      input: CreateOrUpdateListingInput
      idempotencyKey: string
    }) => updateSellerListing(listingId, input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-listings"] })
    },
  })
}
