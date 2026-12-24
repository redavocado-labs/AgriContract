import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  closeListing,
  listMyCategoryProposals,
  listMyPlotFiles,
  previewPlotImport,
  reopenListing,
} from "../api/inventory"

export const sellerInventoryKeys = {
  categoryProposals: ["my-category-proposals"] as const,
  plotFiles: (registryEntryId: string) =>
    ["my-plot-files", registryEntryId] as const,
  plotFilesAll: ["my-plot-files"] as const,
}

export function useCloseListing() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      listingId,
      idempotencyKey,
    }: {
      listingId: string
      idempotencyKey: string
    }) => closeListing(listingId, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-listings"] })
    },
  })
}

export function useReopenListing() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      listingId,
      idempotencyKey,
    }: {
      listingId: string
      idempotencyKey: string
    }) => reopenListing(listingId, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-listings"] })
    },
  })
}

export function useMyCategoryProposals() {
  return useQuery({
    queryKey: sellerInventoryKeys.categoryProposals,
    queryFn: ({ signal }) => listMyCategoryProposals(signal),
    retry: false,
  })
}

export function useMyPlotFiles(registryEntryId: string, enabled = true) {
  return useQuery({
    queryKey: sellerInventoryKeys.plotFiles(registryEntryId),
    queryFn: ({ signal }) => listMyPlotFiles(registryEntryId, signal),
    enabled: enabled && Boolean(registryEntryId),
    retry: false,
  })
}

export function usePreviewPlotImport() {
  return useMutation({
    mutationFn: ({
      declaredProvince,
      kmlContent,
    }: {
      declaredProvince: string
      kmlContent: string
    }) => previewPlotImport(declaredProvince, kmlContent),
  })
}
