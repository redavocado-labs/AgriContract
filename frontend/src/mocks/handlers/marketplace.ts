import { http, HttpResponse } from "msw"

export const MOCK_PROVINCES = [
  { code: "DAK_LAK", name: "Đắk Lắk" },
  { code: "LAM_DONG", name: "Lâm Đồng" },
  { code: "GIA_LAI", name: "Gia Lai" },
  { code: "SON_LA", name: "Sơn La" },
  { code: "DIEN_BIEN", name: "Điện Biên" },
  { code: "QUANG_TRI", name: "Quảng Trị" },
  { code: "DONG_NAI", name: "Đồng Nai" },
  { code: "HO_CHI_MINH", name: "TP. Hồ Chí Minh" },
  { code: "HA_NOI", name: "Hà Nội" },
]

const savedListingIds = new Set<string>([
  "11111111-1111-4111-8111-111111111101",
])

const mockSavedListings = [
  {
    listingId: "11111111-1111-4111-8111-111111111101",
    sellerId: "00000000-0000-4000-8000-000000000002",
    productName: "Cà phê Robusta chế biến ướt sàng 18",
    unitOfMeasure: "KG",
    offeredQuantity: 10000,
    quantityAvailable: 6500,
    minOrderQuantity: 1000,
    askingUnitPrice: "96000.00",
    status: "AVAILABLE",
    listingVersionToken: "v1-saved-1",
    commodity: "COFFEE",
    regionText: "Buôn Ma Thuột, Đắk Lắk",
    declaredQualitySpec: {
      commodity: "COFFEE",
      type: "ROBUSTA",
      moisturePercent: 12.5,
      foreignMatterPercent: 0.5,
      blackBrokenBeansPercent: 2,
    },
    sellerReputation: { score: 92, locked: false },
  },
  {
    listingId: "11111111-1111-4111-8111-111111111102",
    sellerId: "00000000-0000-4000-8000-000000000003",
    productName: "Cà phê Arabica Cầu Đất vụ 2025",
    unitOfMeasure: "KG",
    offeredQuantity: 3000,
    quantityAvailable: 0,
    minOrderQuantity: 500,
    askingUnitPrice: "135000.00",
    status: "CLOSED",
    listingVersionToken: "v1-saved-2",
    commodity: "COFFEE",
    regionText: "Đà Lạt, Lâm Đồng",
    declaredQualitySpec: {
      commodity: "COFFEE",
      type: "ARABICA",
      moisturePercent: 12,
      foreignMatterPercent: 0.3,
      blackBrokenBeansPercent: 1.5,
    },
    sellerReputation: { score: 88, locked: false },
  },
]

export const marketplaceHandlers = [
  http.get("*/api/v1/reference/provinces", () =>
    HttpResponse.json(MOCK_PROVINCES)
  ),
  http.get("*/api/v1/listings/suggestions", ({ request }) => {
    const q = (new URL(request.url).searchParams.get("q") ?? "")
      .trim()
      .toLowerCase()
    if (q.length < 2) {
      return HttpResponse.json(
        { code: "VALIDATION_ERROR", message: "q too short" },
        { status: 400 }
      )
    }
    const items = [
      { text: "Cà phê Robusta chế biến ướt", kind: "PRODUCT" },
      { text: "Cà phê Arabica Cầu Đất", kind: "PRODUCT" },
      { text: "Đắk Lắk", kind: "REGION" },
      { text: "Lâm Đồng", kind: "REGION" },
    ].filter((item) => item.text.toLowerCase().includes(q))
    return HttpResponse.json(items)
  }),
  http.get("*/api/v1/listings/saved", () => {
    const content = mockSavedListings.filter((item) =>
      savedListingIds.has(item.listingId)
    )
    return HttpResponse.json({
      content,
      page: 0,
      totalPages: content.length > 0 ? 1 : 0,
      totalElements: content.length,
      reputationStatus: "AVAILABLE",
    })
  }),
  http.put("*/api/v1/listings/:listingId/saved", ({ params }) => {
    savedListingIds.add(String(params.listingId))
    return new HttpResponse(null, { status: 204 })
  }),
  http.delete("*/api/v1/listings/:listingId/saved", ({ params }) => {
    savedListingIds.delete(String(params.listingId))
    return new HttpResponse(null, { status: 204 })
  }),
]
