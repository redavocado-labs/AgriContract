import type { AppRole } from "@/shared/auth/auth-store"
import type {
  CategorySummary,
  PlotRegistryItem,
  SellerListing,
} from "@/features/seller-catalog"
import { SELLER_ID } from "./bf04-fixtures"

const mockPlots: PlotRegistryItem[] = [
  {
    registryEntryId: "91000000-0000-4000-8000-000000000001",
    householdLabel: "Hộ Y Blưk Niê - Cư M'gar",
    geometryType: "POLYGON",
    areaHectares: 3.4,
    source: "KML",
    declaredProvince: "DAK_LAK",
    geoVerificationStatus: "CHECKED",
    geoRiskLevel: "LOW_RISK",
    importedAt: "2026-11-20T03:00:00.000Z",
  },
  {
    registryEntryId: "91000000-0000-4000-8000-000000000002",
    householdLabel: "Hộ Nguyễn Văn Hùng - Ea Kar",
    geometryType: "POINT",
    areaHectares: null,
    source: "MANUAL_PIN",
    declaredProvince: "DAK_LAK",
    geoVerificationStatus: "PENDING",
    geoRiskLevel: null,
    importedAt: "2026-11-25T05:30:00.000Z",
  },
]

const mockCategories: CategorySummary[] = [
  {
    categoryId: "cat-robusta-01",
    name: "Cà phê nhân Robusta",
    commodity: "COFFEE",
  },
  {
    categoryId: "cat-arabica-01",
    name: "Cà phê nhân Arabica",
    commodity: "COFFEE",
  },
]

const mockListings: SellerListing[] = [
  {
    listingId: "71000000-0000-4000-8000-000000000001",
    sellerId: SELLER_ID,
    productId: "61000000-0000-4000-8000-000000000001",
    productName: "Cà phê nhân Robusta S18 Ea Kar",
    unitOfMeasure: "KG",
    offeredQuantity: 20000,
    quantityAvailable: 12000,
    minOrderQuantity: 2000,
    askingUnitPrice: "65000.00",
    status: "PARTIALLY_COMMITTED",
    listingVersionToken: "v-mock-1",
    registryEntryIds: ["91000000-0000-4000-8000-000000000001"],
    categoryId: "cat-robusta-01",
    commodity: "COFFEE",
    regionText: "Đắk Lắk",
    declaredQualitySpec: {
      commodity: "COFFEE",
      type: "ROBUSTA",
      moisturePercent: 12.5,
      foreignMatterPercent: 0.5,
      blackBrokenBeansPercent: 2,
    },
    cropYear: 2026,
    harvestSeason: "Vụ mùa 2025-2026",
    certifications: ["EUDR", "4C"],
    packagingDeclaration: "Bao đay 60 kg",
    warehouseLocation: "Kho Ea Kar",
    estimatedAvailabilityDate: "2026-12-10",
    traceabilityEvidencePackageId: null,
  },
]

export function handleSellerCatalogMock(
  method: string,
  path: string,
  params: Record<string, unknown>,
  body: unknown,
  contentType: string,
  viewer: AppRole
): { status: number; data?: unknown } | null {
  if (
    !path.startsWith("/api/v1/plots") &&
    !path.startsWith("/api/v1/categories") &&
    !path.startsWith("/api/v1/products") &&
    path !== "/api/v1/listings/seller" &&
    !(path === "/api/v1/listings" && method === "post") &&
    !(path.startsWith("/api/v1/listings/") && method === "put")
  ) {
    return null
  }

  if (method === "get" && path === "/api/v1/categories") {
    return { status: 200, data: mockCategories }
  }

  if (viewer !== "SELLER" && !(method === "post" && path === "/api/v1/categories" && viewer === "BUYER")) {
    return {
      status: 403,
      data: {
        timestamp: new Date().toISOString(),
        status: 403,
        error: "Forbidden",
        code: "FORBIDDEN",
        message: "Only SELLER can manage plots, products and listings.",
        path,
        traceId: "mock-trace",
      },
    }
  }

  if (method === "get" && path === "/api/v1/plots") {
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return {
      status: 200,
      data: {
        content: mockPlots.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: mockPlots.length,
        totalPages: Math.max(1, Math.ceil(mockPlots.length / size)),
      },
    }
  }

  if (method === "post" && path === "/api/v1/plots") {
    if (contentType.includes("kml") || typeof body === "string") {
      const kml = typeof body === "string" ? body : ""
      if (!kml.includes("<Placemark")) {
        return {
          status: 400,
          data: {
            timestamp: new Date().toISOString(),
            status: 400,
            error: "Bad Request",
            code: "NO_PLACEMARK_IMPORTED",
            message: "No placemark could be imported. Tệp không có thẻ Placemark hợp lệ.",
            path,
            traceId: "mock-trace",
          },
        }
      }
      const id = `91000000-0000-4000-8000-${String(mockPlots.length + 1).padStart(12, "0")}`
      const province = String(params.declaredProvince ?? "DAK_LAK")
      const created = {
        registryEntryId: id,
        householdLabel: "Hộ nhập từ KML #1",
        geometryType: "POLYGON" as const,
        geometryWkt: "POLYGON((108.0 12.6,108.01 12.6,108.01 12.61,108.0 12.6))",
        geometryHash: "abc123",
        areaHectares: 2.8,
        source: "KML" as const,
        accuracyMeters: null,
        verificationLevel: "KML_POLYGON",
        declaredProvince: province,
        geoVerificationStatus: "CHECKED" as const,
        geoRiskLevel: "LOW_RISK" as const,
        importedAt: new Date().toISOString(),
      }
      mockPlots.unshift({
        registryEntryId: created.registryEntryId,
        householdLabel: created.householdLabel,
        geometryType: created.geometryType,
        areaHectares: created.areaHectares,
        source: created.source,
        declaredProvince: created.declaredProvince,
        geoVerificationStatus: created.geoVerificationStatus,
        geoRiskLevel: created.geoRiskLevel,
        importedAt: created.importedAt,
      })
      return {
        status: 201,
        data: {
          created: [created],
          updated: [],
          rejected: kml.includes("BAD_PLOT")
            ? [{ placemark: "BAD_PLOT", reason: "Đa giác tự cắt hoặc thiếu tọa độ khép kín." }]
            : [],
        },
      }
    }

    const pin = body as {
      householdLabel: string
      areaHectares: number
      accuracyMeters?: number
      declaredProvince: string
    }
    const id = `91000000-0000-4000-8000-${String(mockPlots.length + 1).padStart(12, "0")}`
    const created = {
      registryEntryId: id,
      householdLabel: pin.householdLabel,
      geometryType: "POINT" as const,
      geometryWkt: "POINT(108.05 12.66)",
      geometryHash: "pin123",
      areaHectares: pin.areaHectares,
      source: "MANUAL_PIN" as const,
      accuracyMeters: pin.accuracyMeters ?? null,
      verificationLevel: "MANUAL_PIN",
      declaredProvince: pin.declaredProvince,
      geoVerificationStatus: "CHECKED" as const,
      geoRiskLevel: "LOW_RISK" as const,
      importedAt: new Date().toISOString(),
    }
    mockPlots.unshift({
      registryEntryId: created.registryEntryId,
      householdLabel: created.householdLabel,
      geometryType: "POINT",
      areaHectares: null,
      source: "MANUAL_PIN",
      declaredProvince: created.declaredProvince,
      geoVerificationStatus: "CHECKED",
      geoRiskLevel: "LOW_RISK",
      importedAt: created.importedAt,
    })
    return { status: 201, data: created }
  }

  if (method === "post" && path === "/api/v1/categories") {
    const payload = body as { name: string }
    return {
      status: 201,
      data: {
        categoryId: `cat-${Date.now()}`,
        name: payload.name,
        status: "PENDING",
        rejectionReason: null,
        proposedBy: SELLER_ID,
        commodity: null,
      },
    }
  }

  if (method === "post" && path === "/api/v1/products") {
    const payload = body as {
      name: string
      unit: string
      categoryId: string
      imageUrls: string[]
      cropYear?: number
      harvestSeason?: string
      certifications?: string[]
    }
    return {
      status: 201,
      data: {
        productId: `61000000-0000-4000-8000-${String(Date.now()).slice(-12)}`,
        name: payload.name,
        unit: payload.unit,
        categoryId: payload.categoryId,
        images: payload.imageUrls,
        cropYear: payload.cropYear ?? null,
        harvestSeason: payload.harvestSeason ?? null,
        certifications: payload.certifications ?? null,
      },
    }
  }

  if (method === "get" && path === "/api/v1/listings/seller") {
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return {
      status: 200,
      data: {
        content: mockListings.slice(page * size, (page + 1) * size),
        page,
        totalPages: Math.max(1, Math.ceil(mockListings.length / size)),
        totalElements: mockListings.length,
      },
    }
  }

  if (method === "post" && path === "/api/v1/listings") {
    const payload = body as Omit<SellerListing, "listingId" | "sellerId" | "quantityAvailable" | "status" | "listingVersionToken">
    const created: SellerListing = {
      ...payload,
      listingId: `71000000-0000-4000-8000-${String(mockListings.length + 1).padStart(12, "0")}`,
      sellerId: SELLER_ID,
      quantityAvailable: payload.offeredQuantity,
      status: "AVAILABLE",
      listingVersionToken: "v-mock-new",
    }
    mockListings.unshift(created)
    return { status: 201, data: created }
  }

  const putMatch = path.match(/^\/api\/v1\/listings\/([^/]+)$/)
  if (method === "put" && putMatch) {
    const idx = mockListings.findIndex((item) => item.listingId === putMatch[1])
    if (idx < 0) return { status: 404, data: { code: "LISTING_NOT_FOUND", status: 404 } }
    const existing = mockListings[idx]!
    const payload = body as Partial<SellerListing>
    const updated: SellerListing = {
      ...existing,
      ...payload,
      listingVersionToken: `v-mock-${Date.now()}`,
    }
    mockListings[idx] = updated
    return { status: 200, data: updated }
  }

  return null
}
