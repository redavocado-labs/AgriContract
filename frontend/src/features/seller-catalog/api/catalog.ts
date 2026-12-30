import { z } from "zod"
import { apiClient, newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { plotReviewStatuses } from "@/features/plots"

const numOrDecimal = z
  .union([z.number(), z.string().regex(/^\d+(?:\.\d+)?$/)])
  .transform(Number)

export const plotRegistryItemSchema = z.object({
  registryEntryId: z.string().min(1),
  householdLabel: z.string().min(1),
  geometryType: z.enum(["POINT", "POLYGON", "MULTIPOLYGON"]),
  areaHectares: numOrDecimal.nullable(),
  source: z.enum(["KML_IMPORT", "MANUAL_PIN"]),
  declaredProvince: z.string().min(1).nullable(),
  geoVerificationStatus: z.enum(["PENDING", "CHECKED", "UNVERIFIED"]),
  geoRiskLevel: z.enum(["LOW_RISK", "HIGH_RISK", "INCONCLUSIVE"]).nullable(),
  importedAt: z.string(),
  // UC10/UC11/UC12 (issue 765): verification level, latest extract scan, field photo and the plot's latest review
  verificationLevel: z.enum(["SELF_DECLARED", "CADASTRAL_BACKED"]).default("SELF_DECLARED"),
  cadastralExtractStatus: z.enum(["PENDING_SCAN", "ACCEPTED", "REJECTED"]).nullable().default(null),
  fieldPhotoVerifiedAt: z.string().nullable().default(null),
  review: z
    .object({
      reviewId: z.string().min(1),
      status: z.enum(plotReviewStatuses),
      // plain strings: a reason this build does not know (e.g. LAND_DOCUMENT, D152) must not fail the page
      reasons: z.array(z.string()),
      note: z.string().nullable(),
      decidedAt: z.string().nullable(),
    })
    .nullable()
    .default(null),
})
export type PlotRegistryItem = z.infer<typeof plotRegistryItemSchema>

/** UC10/UC11 upload cap of product-service and the gateway (10 MiB). */
export const PLOT_FILE_MAX_BYTES = 10 * 1024 * 1024
export const CADASTRAL_EXTRACT_TYPES = ["image/jpeg", "image/png", "application/pdf"] as const
export const FIELD_PHOTO_TYPES = ["image/jpeg"] as const

const typeByExtension: Record<string, string> = {
  pdf: "application/pdf",
  jpg: "image/jpeg",
  jpeg: "image/jpeg",
  png: "image/png",
}

/**
 * Content type of an evidence file: the browser's MIME type, "image/jpg" read as "image/jpeg",
 * and the file extension when the browser gives none. Empty when neither says anything.
 */
export function plotFileContentType(file: File): string {
  const type = file.type.toLowerCase()
  if (type === "image/jpg") return "image/jpeg"
  if (type) return type
  const extension = file.name.split(".").pop()?.toLowerCase() ?? ""
  return file.name.includes(".") ? (typeByExtension[extension] ?? "") : ""
}

export const plotRegistryPageSchema = z.object({
  content: z.array(plotRegistryItemSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().positive(),
  totalElements: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
})
export type PlotRegistryPage = z.infer<typeof plotRegistryPageSchema>

export const plotResponseSchema = z.object({
  registryEntryId: z.string().min(1),
  householdLabel: z.string().min(1),
  geometryType: z.enum(["POINT", "POLYGON", "MULTIPOLYGON"]),
  geometryWkt: z.string().nullish(),
  geometryHash: z.string().nullish(),
  areaHectares: numOrDecimal.nullish(),
  source: z.enum(["KML_IMPORT", "MANUAL_PIN"]),
  accuracyMeters: numOrDecimal.nullish(),
  verificationLevel: z.string().nullish(),
  declaredProvince: z.string().min(1).nullable(),
  geoVerificationStatus: z.enum(["PENDING", "CHECKED", "UNVERIFIED"]),
  geoRiskLevel: z.enum(["LOW_RISK", "HIGH_RISK", "INCONCLUSIVE"]).nullable(),
  importedAt: z.string(),
})
export type PlotResponse = z.infer<typeof plotResponseSchema>

export const plotImportResultSchema = z.object({
  created: z.array(plotResponseSchema),
  updated: z.array(plotResponseSchema).default([]),
  rejected: z.array(
    z.object({
      placemark: z.string(),
      reason: z.string(),
    })
  ),
})
export type PlotImportResult = z.infer<typeof plotImportResultSchema>

export interface AddPlotManuallyInput {
  householdLabel: string
  latitude: number
  longitude: number
  areaHectares: number
  accuracyMeters?: number
  declaredProvince: string
}

export async function listMyPlots(
  page: number,
  size = 20,
  signal?: AbortSignal
): Promise<PlotRegistryPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/plots", {
    params: { page, size },
    signal,
  })
  return plotRegistryPageSchema.parse(data)
}

export async function addPlotManually(
  input: AddPlotManuallyInput,
  idempotencyKey: string
): Promise<PlotResponse> {
  const body = {
    householdLabel: input.householdLabel.trim(),
    latitude: input.latitude,
    longitude: input.longitude,
    areaHectares: input.areaHectares,
    ...(input.accuracyMeters !== undefined
      ? { accuracyMeters: input.accuracyMeters }
      : {}),
    declaredProvince: input.declaredProvince,
  }
  const { data } = await apiClient.post<unknown>("/api/v1/plots", body, {
    headers: {
      "Content-Type": "application/json",
      "Idempotency-Key": idempotencyKey,
    },
  })
  return plotResponseSchema.parse(data)
}

export async function importPlotsKml(
  declaredProvince: string,
  kmlContent: string,
  idempotencyKey: string
): Promise<PlotImportResult> {
  const { data } = await apiClient.post<unknown>("/api/v1/plots", kmlContent, {
    params: { declaredProvince },
    headers: {
      "Content-Type": "application/vnd.google-earth.kml+xml",
      "Idempotency-Key": idempotencyKey,
    },
  })
  return plotImportResultSchema.parse(data)
}

export const plotFileAcceptedSchema = z.object({
  registryEntryId: z.string().min(1),
  fileId: z.string().min(1),
  verificationLevel: z.string().nullish(),
})
export type PlotFileAccepted = z.infer<typeof plotFileAcceptedSchema>

export interface UpdatePlotPinInput {
  householdLabel?: string
  latitude: number
  longitude: number
  areaHectares: number
  accuracyMeters?: number
  declaredProvince: string
}

export async function updatePlotWithPin(
  registryEntryId: string,
  input: UpdatePlotPinInput,
  idempotencyKey: string
): Promise<PlotRegistryItem> {
  const body = {
    ...(input.householdLabel ? { householdLabel: input.householdLabel } : {}),
    latitude: input.latitude,
    longitude: input.longitude,
    areaHectares: input.areaHectares,
    ...(input.accuracyMeters !== undefined
      ? { accuracyMeters: input.accuracyMeters }
      : {}),
    declaredProvince: input.declaredProvince,
  }
  const { data } = await apiClient.patch<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}`,
    body,
    {
      headers: {
        "Content-Type": "application/json",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return plotRegistryItemSchema.parse(data)
}

export async function updatePlotWithKml(
  registryEntryId: string,
  declaredProvince: string,
  kmlContent: string,
  idempotencyKey: string
): Promise<PlotRegistryItem> {
  const { data } = await apiClient.patch<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}`,
    kmlContent,
    {
      params: { declaredProvince },
      headers: {
        "Content-Type": "application/vnd.google-earth.kml+xml",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return plotRegistryItemSchema.parse(data)
}

export async function deletePlot(
  registryEntryId: string,
  idempotencyKey = newIdempotencyKey()
): Promise<void> {
  try {
    await apiClient.delete(
      `/api/v1/plots/${encodeURIComponent(registryEntryId)}`,
      { headers: { "Idempotency-Key": idempotencyKey } }
    )
  } catch (error) {
    if (parseApiError(error).status === 404) return
    throw error
  }
}

export async function uploadCadastralExtract(
  registryEntryId: string,
  file: File,
  idempotencyKey: string
): Promise<PlotFileAccepted> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}/cadastral-extract`,
    file,
    {
      headers: {
        "Content-Type": plotFileContentType(file) || "application/octet-stream",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return plotFileAcceptedSchema.parse(data)
}

export async function submitFieldPhoto(
  registryEntryId: string,
  file: File,
  idempotencyKey: string
): Promise<PlotFileAccepted> {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/plots/${encodeURIComponent(registryEntryId)}/field-photos`,
    file,
    {
      headers: {
        "Content-Type": plotFileContentType(file) || "image/jpeg",
        "Idempotency-Key": idempotencyKey,
      },
    }
  )
  return plotFileAcceptedSchema.parse(data)
}

export const categorySummarySchema = z.object({
  categoryId: z.string().min(1),
  name: z.string().min(1),
  commodity: z.string().nullable(),
})
export type CategorySummary = z.infer<typeof categorySummarySchema>

export const categoryStatusSchema = z.enum([
  "PENDING",
  "APPROVED",
  "REJECTED",
  "ARCHIVED",
])
export type CategoryStatus = z.infer<typeof categoryStatusSchema>

export const CATEGORY_STATUS_LABEL: Record<CategoryStatus, string> = {
  PENDING: "Chờ duyệt",
  APPROVED: "Đã duyệt",
  REJECTED: "Bị từ chối",
  ARCHIVED: "Đã lưu trữ",
}

export const categoryResponseSchema = z.object({
  categoryId: z.string().min(1),
  name: z.string().min(1),
  status: categoryStatusSchema,
  rejectionReason: z.string().nullish(),
  proposedBy: z.string().nullish(),
  commodity: z.string().nullish(),
})
export type CategoryResponse = z.infer<typeof categoryResponseSchema>

export async function listApprovedCategories(
  signal?: AbortSignal
): Promise<CategorySummary[]> {
  const { data } = await apiClient.get<unknown>("/api/v1/categories", {
    signal,
  })
  return z.array(categorySummarySchema).parse(data)
}

export async function proposeCategory(
  name: string,
  idempotencyKey: string = newIdempotencyKey()
): Promise<CategoryResponse> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/categories",
    {
      name: name.trim(),
    },
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return categoryResponseSchema.parse(data)
}

export const productResponseSchema = z.object({
  productId: z.string().min(1),
  name: z.string().min(1),
  unit: z.string().min(1),
  categoryId: z.string().min(1),
  images: z.array(z.string()),
  cropYear: z.number().int().nullable(),
  harvestSeason: z.string().nullable(),
  certifications: z.array(z.string()).nullable(),
})
export type ProductResponse = z.infer<typeof productResponseSchema>

export const PRODUCT_IMAGE_MAX_BYTES = 5 * 1024 * 1024
export const PRODUCT_IMAGE_TYPES = ["image/jpeg", "image/png"] as const
export const PRODUCT_IMAGES_MAX = 5

const productImageAcceptedSchema = z.object({
  imageId: z.string().uuid(),
  imageUrl: z.string().url(),
  status: z.enum(["PROCESSING", "READY", "FAILED"]),
})
export type ProductImageAccepted = z.infer<typeof productImageAcceptedSchema>

/** uploadProductImage (issue 839): the raw file; the returned imageUrl goes into the product's imageUrls. */
export async function uploadProductImage(
  file: File,
  idempotencyKey: string
): Promise<ProductImageAccepted> {
  const { data } = await apiClient.post<unknown>("/api/v1/product-images", file, {
    headers: {
      "Content-Type": plotFileContentType(file) || "application/octet-stream",
      "Idempotency-Key": idempotencyKey,
    },
  })
  return productImageAcceptedSchema.parse(data)
}

export interface CreateProductInput {
  name: string
  unit: string
  categoryId: string
  imageUrls: string[]
  cropYear?: number
  harvestSeason?: string
  certifications?: string[]
}

function productWireBody(input: CreateProductInput) {
  return {
    name: input.name.trim(),
    unit: input.unit.trim(),
    categoryId: input.categoryId,
    imageUrls: input.imageUrls,
    ...(input.cropYear ? { cropYear: input.cropYear } : {}),
    ...(input.harvestSeason?.trim()
      ? { harvestSeason: input.harvestSeason.trim() }
      : {}),
    ...(input.certifications?.length
      ? { certifications: input.certifications }
      : {}),
  }
}

export async function createProduct(
  input: CreateProductInput,
  idempotencyKey: string = newIdempotencyKey()
): Promise<ProductResponse> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/products",
    productWireBody(input),
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return productResponseSchema.parse(data)
}

export async function getProduct(productId: string): Promise<ProductResponse> {
  const { data } = await apiClient.get<unknown>(
    `/api/v1/products/${encodeURIComponent(productId)}`
  )
  return productResponseSchema.parse(data)
}

/** Replaces every writable field; an optional field left out is cleared. */
export async function updateProduct(
  productId: string,
  input: CreateProductInput,
  idempotencyKey: string
): Promise<ProductResponse> {
  const { data } = await apiClient.put<unknown>(
    `/api/v1/products/${encodeURIComponent(productId)}`,
    productWireBody(input),
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return productResponseSchema.parse(data)
}

/** updateProduct takes the whole product, so the other fields are read first and sent back unchanged. */
export async function updateProductImages(
  productId: string,
  imageUrls: string[],
  idempotencyKey: string
): Promise<ProductResponse> {
  const product = await getProduct(productId)
  return updateProduct(
    productId,
    {
      name: product.name,
      unit: product.unit,
      categoryId: product.categoryId,
      imageUrls,
      cropYear: product.cropYear ?? undefined,
      harvestSeason: product.harvestSeason ?? undefined,
      certifications: product.certifications ?? undefined,
    },
    idempotencyKey
  )
}

const qualitySpecSchema = z.object({
  commodity: z.literal("COFFEE"),
  type: z.enum(["ARABICA", "ROBUSTA"]),
  moisturePercent: z.number(),
  foreignMatterPercent: z.number(),
  blackBrokenBeansPercent: z.number(),
})

export const sellerListingSchema = z.object({
  listingId: z.string().min(1),
  sellerId: z.string().min(1),
  productId: z.string().min(1),
  productName: z.string().min(1),
  unitOfMeasure: z.string().min(1),
  offeredQuantity: numOrDecimal,
  quantityAvailable: numOrDecimal.nullable(),
  minOrderQuantity: numOrDecimal.nullable(),
  askingUnitPrice: z.string().regex(/^\d+\.\d{2}$/),
  status: z.enum([
    "DRAFT",
    "AVAILABLE",
    "PARTIALLY_COMMITTED",
    "PAUSED",
    "CLOSED",
  ]),
  listingVersionToken: z.string().min(1),
  registryEntryIds: z.array(z.string()),
  categoryId: z.string().nullish(),
  commodity: z.string().nullish(),
  regionText: z.string().nullish(),
  declaredQualitySpec: qualitySpecSchema.nullish(),
  legacyQualitySpecMissing: z.boolean().optional(),
  cropYear: z.number().int().nullish(),
  harvestSeason: z.string().nullish(),
  certifications: z.array(z.string()).nullish(),
  packagingDeclaration: z.string().nullish(),
  warehouseLocation: z.string().nullish(),
  estimatedAvailabilityDate: z.string().nullish(),
  traceabilityEvidencePackageId: z.string().nullish(),
  suspended: z.boolean().optional().default(false),
  suspendedReason: z.string().nullish(),
  closeReason: z.string().nullish(),
  reservedOffers: z.number().int().min(0).optional(),
})
export type SellerListing = z.infer<typeof sellerListingSchema>

export const sellerListingPageSchema = z.object({
  content: z.array(sellerListingSchema),
  page: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
  totalElements: z.number().int().nonnegative(),
})
export type SellerListingPage = z.infer<typeof sellerListingPageSchema>

export interface CreateOrUpdateListingInput {
  productId: string
  productName: string
  offeredQuantity: number
  minOrderQuantity: number
  askingUnitPrice: string
  registryEntryIds: string[]
  regionText: string
  declaredQualitySpec: {
    commodity: "COFFEE"
    type: "ARABICA" | "ROBUSTA"
    moisturePercent: number
    foreignMatterPercent: number
    blackBrokenBeansPercent: number
  }
  packagingDeclaration?: string
  warehouseLocation?: string
  estimatedAvailabilityDate?: string
  traceabilityEvidencePackageId?: string
}

function listingWireBody(input: CreateOrUpdateListingInput) {
  return {
    productId: input.productId.trim(),
    productName: input.productName.trim(),
    unitOfMeasure: "KG" as const,
    offeredQuantity: input.offeredQuantity,
    minOrderQuantity: input.minOrderQuantity,
    askingUnitPrice: input.askingUnitPrice,
    registryEntryIds: input.registryEntryIds,
    regionText: input.regionText.trim(),
    declaredQualitySpec: input.declaredQualitySpec,
    ...(input.packagingDeclaration?.trim()
      ? { packagingDeclaration: input.packagingDeclaration.trim() }
      : {}),
    ...(input.warehouseLocation?.trim()
      ? { warehouseLocation: input.warehouseLocation.trim() }
      : {}),
    ...(input.estimatedAvailabilityDate
      ? { estimatedAvailabilityDate: input.estimatedAvailabilityDate }
      : {}),
    ...(input.traceabilityEvidencePackageId?.trim()
      ? {
          traceabilityEvidencePackageId:
            input.traceabilityEvidencePackageId.trim(),
        }
      : {}),
  }
}

export async function listSellerListings(
  page: number,
  size = 20,
  signal?: AbortSignal
): Promise<SellerListingPage> {
  const { data } = await apiClient.get<unknown>("/api/v1/listings/seller", {
    params: { page, size },
    signal,
  })
  return sellerListingPageSchema.parse(data)
}

export async function createSellerListing(
  input: CreateOrUpdateListingInput,
  idempotencyKey: string
): Promise<SellerListing> {
  const { data } = await apiClient.post<unknown>(
    "/api/v1/listings",
    listingWireBody(input),
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return sellerListingSchema.parse(data)
}

export async function updateSellerListing(
  listingId: string,
  input: CreateOrUpdateListingInput,
  idempotencyKey: string
): Promise<SellerListing> {
  const { data } = await apiClient.put<unknown>(
    `/api/v1/listings/${encodeURIComponent(listingId)}`,
    listingWireBody(input),
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return sellerListingSchema.parse(data)
}

const catalogErrors: Record<string, string> = {
  NO_PLACEMARK_IMPORTED:
    "Không có lô nào trong tệp KML được lưu. Kiểm tra chi tiết từng lô bên dưới.",
  INVALID_KML: "Tệp KML không đúng cấu trúc XML/KML hợp lệ.",
  KML_TOO_LARGE: "Tệp KML vượt quá giới hạn dung lượng 5 MB.",
  PLOT_VERIFICATION_PENDING:
    "Có lô đất vẫn đang chờ kiểm tra nền rừng (PENDING), chưa thể đưa vào nguồn hàng.",
  PLOT_NOT_OWNED: "Có lô đất không thuộc tài khoản người bán hiện tại.",
  CATEGORY_NOT_APPROVED:
    "Ngành hàng chưa được Bộ phận vận hành phê duyệt, chưa thể tạo sản phẩm.",
  EMAIL_NOT_VERIFIED: "Bạn cần xác minh email trước khi đề xuất ngành hàng.",
  PRODUCT_NOT_FOUND: "Không tìm thấy sản phẩm đã chọn.",
  NOT_PRODUCT_OWNER:
    "Sản phẩm không thuộc tổ chức của bạn, hoặc bạn chưa có quyền giao dịch.",
  LISTING_NOT_FOUND: "Không tìm thấy nguồn hàng cần sửa.",
  LISTING_FORBIDDEN: "Bạn không có quyền sửa nguồn hàng này.",
  INSUFFICIENT_OFFERED_QUANTITY:
    "Tổng khối lượng chào bán mới nhỏ hơn khối lượng đã giữ hàng.",
  IDEMPOTENCY_KEY_REUSED:
    "Mã giao dịch đã được dùng cho nội dung khác. Vui lòng thử lại.",
  VALIDATION_FAILED: "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra các trường.",
  PLOT_NOT_FOUND: "Không tìm thấy lô đất, có thể lô đã bị xoá.",
  NOT_PLOT_OWNER: "Lô đất này không thuộc tài khoản của bạn.",
  PLOT_UNDER_REVIEW:
    "Lô đất đang được vận hành xem xét, chưa thể sửa hoặc xoá cho tới khi có kết luận.",
  FILE_TOO_LARGE: "Tệp vượt quá 10 MB. Vui lòng chọn tệp nhỏ hơn.",
  PLOT_REEVALUATION_NOT_ALLOWED:
    "Chỉ lô có rủi ro rừng cao hoặc chưa kết luận mới được gửi ảnh tại vườn để đánh giá lại.",
  PHOTO_GPS_MISSING:
    "Ảnh không có dữ liệu vị trí GPS. Bật định vị cho máy ảnh rồi chụp lại tại vườn.",
  PHOTO_TOO_OLD:
    "Ảnh không có ngày chụp hoặc đã chụp quá 7 ngày. Vui lòng chụp ảnh mới tại vườn.",
  // MSG25
  PHOTO_OUTSIDE_PLOT:
    "Ảnh không được chụp bên trong lô đất đã đăng ký. Hãy chụp ảnh mới tại lô bằng máy ảnh.",
}

/** Errors of uploading product images and of saving a product with them, where the limits differ from plot files. */
export function productImageErrorMessage(error: unknown): string {
  const { status } = parseApiError(error)
  if (status === 413) return "Ảnh vượt quá 5 MB. Vui lòng chọn ảnh nhỏ hơn."
  if (status === 400)
    return "Có ảnh không hợp lệ hoặc không qua được kiểm tra an toàn. Hãy bỏ ảnh đó và tải ảnh JPG hoặc PNG khác."
  return catalogErrorMessage(error)
}

export function catalogErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)
  if (parsed.code === "NO_PLACEMARK_IMPORTED" && parsed.message) {
    return parsed.message
  }
  if (Object.hasOwn(catalogErrors, parsed.code)) {
    return catalogErrors[parsed.code] ?? "Yêu cầu không thành công."
  }
  if (parsed.status === 401)
    return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
  if (parsed.status === 403)
    return "Chỉ tài khoản Bên bán đã xác minh mới được thực hiện thao tác này."
  if (parsed.status === 413)
    return "Tệp vượt quá giới hạn dung lượng cho phép."
  if (parsed.status >= 500)
    return "Dịch vụ sản phẩm tạm thời không khả dụng. Vui lòng thử lại sau."
  if (error instanceof Error && !parsed.status) return error.message
  return parsed.message
}
