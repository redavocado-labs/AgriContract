import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  addPlotManually,
  createProduct,
  createSellerListing,
  deletePlot,
  getProduct,
  importPlotsKml,
  listApprovedCategories,
  listMyPlots,
  listSellerListings,
  proposeCategory,
  submitFieldPhoto,
  updatePlotWithKml,
  updatePlotWithPin,
  updateProductImages,
  updateSellerListing,
  uploadCadastralExtract,
  uploadProductImage,
  type AddPlotManuallyInput,
  type CreateOrUpdateListingInput,
  type CreateProductInput,
  type UpdatePlotPinInput,
} from "../api/catalog"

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
      declaredProvince: string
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
    mutationFn: (arg: string | { name: string; idempotencyKey: string }) =>
      typeof arg === "string"
        ? proposeCategory(arg)
        : proposeCategory(arg.name, arg.idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["approved-categories"] })
      void cache.invalidateQueries({ queryKey: ["my-category-proposals"] })
    },
  })
}

export function useCreateProduct() {
  return useMutation({
    mutationFn: (
      arg: CreateProductInput | { input: CreateProductInput; idempotencyKey: string }
    ) =>
      "input" in arg
        ? createProduct(arg.input, arg.idempotencyKey)
        : createProduct(arg),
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

export function useUpdatePlotWithPin() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      registryEntryId,
      input,
      idempotencyKey,
    }: {
      registryEntryId: string
      input: UpdatePlotPinInput
      idempotencyKey: string
    }) => updatePlotWithPin(registryEntryId, input, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useUpdatePlotWithKml() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      registryEntryId,
      declaredProvince,
      kmlContent,
      idempotencyKey,
    }: {
      registryEntryId: string
      declaredProvince: string
      kmlContent: string
      idempotencyKey: string
    }) => updatePlotWithKml(registryEntryId, declaredProvince, kmlContent, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useDeletePlot() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: (registryEntryId: string) => deletePlot(registryEntryId),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useUploadCadastralExtract() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      registryEntryId,
      file,
      idempotencyKey,
    }: {
      registryEntryId: string
      file: File
      idempotencyKey: string
    }) => uploadCadastralExtract(registryEntryId, file, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useSubmitFieldPhoto() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      registryEntryId,
      file,
      idempotencyKey,
    }: {
      registryEntryId: string
      file: File
      idempotencyKey: string
    }) => submitFieldPhoto(registryEntryId, file, idempotencyKey),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["seller-plots"] })
    },
  })
}

export function useProduct(productId: string, enabled: boolean) {
  return useQuery({
    queryKey: ["seller-product", productId],
    queryFn: () => getProduct(productId),
    enabled: enabled && productId !== "",
  })
}

export function useUploadProductImage() {
  return useMutation({
    mutationFn: ({ file, idempotencyKey }: { file: File; idempotencyKey: string }) =>
      uploadProductImage(file, idempotencyKey),
  })
}

export function useUpdateProductImages() {
  const cache = useQueryClient()
  return useMutation({
    mutationFn: ({
      productId,
      imageUrls,
      idempotencyKey,
    }: {
      productId: string
      imageUrls: string[]
      idempotencyKey: string
    }) => updateProductImages(productId, imageUrls, idempotencyKey),
    onSuccess: (product) => {
      cache.setQueryData(["seller-product", product.productId], product)
      void cache.invalidateQueries({ queryKey: ["seller-listings"] })
    },
  })
}
