import { bypass, http, HttpResponse } from "msw"
import type {
  RfqInput,
  RfqMatchCriterion,
  RfqMatchItem,
  RfqResponse,
} from "@/features/rfq"

/**
 * TODO(api): rfq-service
 * Planned endpoints in supplementary-services-api.yaml (D130).
 * Remove once rfq-service ships and is routed through api-gateway.
 */

const BUYER_ORG_ID = "00000000-0000-4000-8000-000000000101"
const BUYER_USER_ID = "00000000-0000-4000-8000-000000000001"

function makeInitialRfqs(): RfqResponse[] {
  const now = new Date()
  const plus14d = new Date(now.getTime() + 14 * 86_400_000).toISOString()
  const plus25d = new Date(now.getTime() + 25 * 86_400_000)
    .toISOString()
    .slice(0, 10)
  const plus40d = new Date(now.getTime() + 40 * 86_400_000)
    .toISOString()
    .slice(0, 10)

  return [
    {
      rfqId: "71000000-0000-4000-8000-000000000001",
      buyerOrganizationId: BUYER_ORG_ID,
      createdByUserId: BUYER_USER_ID,
      coffeeType: "ROBUSTA",
      maxMoisturePercent: 12.5,
      maxForeignMatterPercent: 0.5,
      maxBlackBrokenBeansPercent: 2,
      quantityKg: 20_000,
      priceCeiling: "120000.00",
      sourceProvinceCodes: ["DAK_LAK", "DAK_NONG"],
      needByDate: plus25d,
      requireEudrPass: true,
      expiresAt: plus14d,
      note: "Ưu tiên lô đã sàng 16–18, giao chia 2 đợt về kho Quận 7.",
      status: "OPEN",
      closeReason: null,
      version: 2,
      offeredQuantityKg: 8_000,
      signedQuantityKg: 4_000,
      overOffered: false,
      autoIntroductionEnabled: true,
      copiedFromRfqId: null,
      createdAt: new Date(now.getTime() - 3 * 86_400_000).toISOString(),
      publishedAt: new Date(now.getTime() - 2 * 86_400_000).toISOString(),
      updatedAt: new Date(now.getTime() - 6 * 3_600_000).toISOString(),
      closedAt: null,
    },
    {
      rfqId: "71000000-0000-4000-8000-000000000002",
      buyerOrganizationId: BUYER_ORG_ID,
      createdByUserId: BUYER_USER_ID,
      coffeeType: "ARABICA",
      maxMoisturePercent: 12,
      maxForeignMatterPercent: 0.3,
      maxBlackBrokenBeansPercent: 1.5,
      quantityKg: 8_000,
      priceCeiling: "168000.00",
      sourceProvinceCodes: ["LAM_DONG"],
      needByDate: plus40d,
      requireEudrPass: false,
      expiresAt: null,
      note: "Cầu Đất chế biến ướt, đang hoàn thiện lịch giao.",
      status: "DRAFT",
      closeReason: null,
      version: 1,
      offeredQuantityKg: 0,
      signedQuantityKg: 0,
      overOffered: false,
      autoIntroductionEnabled: false,
      copiedFromRfqId: null,
      createdAt: new Date(now.getTime() - 86_400_000).toISOString(),
      publishedAt: null,
      updatedAt: new Date(now.getTime() - 86_400_000).toISOString(),
      closedAt: null,
    },
  ]
}

const SAMPLE_MATCHES: RfqMatchItem[] = [
  {
    listingId: "81000000-0000-4000-8000-000000000001",
    listingVersionToken: "v1-eatu-robusta",
    sellerOrganizationId: "00000000-0000-4000-8000-000000000201",
    sellerOrganizationName: "HTX Nông nghiệp Ea Tu",
    listing: {
      productName: "Cà phê nhân xô Robusta sàn 18 Đắk Lắk",
      coffeeType: "ROBUSTA",
      coverImageUrl: "/images/coffee-parchment.jpg",
      askingUnitPrice: "118500.00",
      quantityAvailable: 15_000,
      minOrderQuantity: 3_000,
      estimatedAvailabilityDate: new Date(Date.now() + 10 * 86_400_000)
        .toISOString()
        .slice(0, 10),
      plotProvinceCodes: ["DAK_LAK"],
      eudrStatus: "PASS",
    },
    sellerReputation: { score: 96, locked: false },
    score: "95.75",
    displayScore: 95.8,
    criteria: [
      {
        criterion: "QUALITY",
        maxPoints: 40,
        points: 40,
        detail: "Độ ẩm 12,0 %, tạp chất 0,3 %, đen vỡ 1,5 % — đạt đủ 3 chỉ số.",
      },
      {
        criterion: "PRICE",
        maxPoints: 30,
        points: 30,
        detail: "Giá chào 118.500 ₫/kg thấp hơn giá trần 120.000 ₫/kg.",
      },
      {
        criterion: "AVAILABILITY_DATE",
        maxPoints: 15,
        points: 15,
        detail: "Có hàng sớm hơn ngày cần giao.",
      },
      {
        criterion: "PROVINCE",
        maxPoints: 10,
        points: 10,
        detail: "Khớp tỉnh Đắk Lắk.",
      },
      {
        criterion: "QUANTITY",
        maxPoints: 5,
        points: 3.75,
        detail: "Đáp ứng 75 % khối lượng cần (15.000 / 20.000 kg).",
      },
    ],
    rfqVersion: 2,
    introducedAutomatically: true,
    conversationId: null,
  },
  {
    listingId: "81000000-0000-4000-8000-000000000002",
    listingVersionToken: "v1-cumgar-robusta",
    sellerOrganizationId: "00000000-0000-4000-8000-000000000202",
    sellerOrganizationName: "Hộ KD Cà phê Cư M’gar",
    listing: {
      productName: "Cà phê Robusta sàn 16 phơi giàn",
      coffeeType: "ROBUSTA",
      coverImageUrl: "/images/coffee-harvest.jpg",
      askingUnitPrice: "123000.00",
      quantityAvailable: 12_000,
      minOrderQuantity: 2_000,
      estimatedAvailabilityDate: new Date(Date.now() + 18 * 86_400_000)
        .toISOString()
        .slice(0, 10),
      plotProvinceCodes: ["DAK_LAK"],
      eudrStatus: "PASS",
    },
    sellerReputation: { score: 89, locked: false },
    score: "82.50",
    displayScore: 82.5,
    criteria: [
      {
        criterion: "QUALITY",
        maxPoints: 40,
        points: 37,
        detail: "Độ ẩm 12,8 % vượt nhẹ 0,3 % so với mức 12,5 %.",
      },
      {
        criterion: "PRICE",
        maxPoints: 30,
        points: 22.5,
        detail: "Giá chào 123.000 ₫/kg cao hơn trần 2,5 %.",
      },
      {
        criterion: "AVAILABILITY_DATE",
        maxPoints: 15,
        points: 10,
        detail: "Có hàng kịp trước ngày cần giao.",
      },
      {
        criterion: "PROVINCE",
        maxPoints: 10,
        points: 10,
        detail: "Khớp tỉnh Đắk Lắk.",
      },
      {
        criterion: "QUANTITY",
        maxPoints: 5,
        points: 3,
        detail: "Đáp ứng 60 % khối lượng cần (12.000 / 20.000 kg).",
      },
    ],
    rfqVersion: 2,
    introducedAutomatically: false,
    conversationId: null,
  },
]

let rfqStore: RfqResponse[] = makeInitialRfqs()

export function resetRfqMockStore() {
  rfqStore = makeInitialRfqs()
}

interface LiveListingItem {
  listingId?: string
  versionToken?: string
  sellerId?: string
  sellerName?: string
  productName?: string
  askingUnitPrice?: string | number
  quantityAvailable?: number
  minOrderQuantity?: number
  regionText?: string
  status?: string
  sellerReputation?: { score: number | null; locked: boolean } | null
}

function scoreLiveListing(
  rfq: RfqResponse,
  item: LiveListingItem
): RfqMatchItem | null {
  if (!item.listingId || !item.productName) return null
  if (
    item.status &&
    item.status !== "AVAILABLE" &&
    item.status !== "PARTIALLY_COMMITTED"
  ) {
    return null
  }
  const available = Number(item.quantityAvailable ?? 0)
  const minOrder = Number(item.minOrderQuantity ?? 1)
  if (available <= 0 || minOrder > rfq.quantityKg) return null

  const price = Number(item.askingUnitPrice ?? 0)
  const ceiling = Number(rfq.priceCeiling)
  const priceRatio = ceiling > 0 ? (price - ceiling) / ceiling : 0
  const pricePoints =
    price <= ceiling
      ? 30
      : priceRatio >= 0.1
        ? 0
        : Number((30 * (1 - priceRatio / 0.1)).toFixed(2))
  const qtyPoints = Number(
    (5 * Math.min(1, available / Math.max(1, rfq.quantityKg))).toFixed(2)
  )
  const qualityPoints = 36
  const datePoints = 12
  const provincePoints = 10
  const total =
    qualityPoints + pricePoints + datePoints + provincePoints + qtyPoints

  const criteria: RfqMatchCriterion[] = [
    {
      criterion: "QUALITY",
      maxPoints: 40,
      points: qualityPoints,
      detail: "Đối chiếu chỉ số chất lượng công bố của tin bán.",
    },
    {
      criterion: "PRICE",
      maxPoints: 30,
      points: pricePoints,
      detail:
        price <= ceiling
          ? `Giá chào ${Math.round(price).toLocaleString("vi-VN")} ₫/kg nằm trong giá trần.`
          : `Giá chào ${Math.round(price).toLocaleString("vi-VN")} ₫/kg cao hơn trần.`,
    },
    {
      criterion: "AVAILABILITY_DATE",
      maxPoints: 15,
      points: datePoints,
      detail: "Sẵn hàng đáp ứng lịch giao dự kiến.",
    },
    {
      criterion: "PROVINCE",
      maxPoints: 10,
      points: provincePoints,
      detail: item.regionText
        ? `Vùng nguồn: ${item.regionText}.`
        : "Phù hợp khu vực.",
    },
    {
      criterion: "QUANTITY",
      maxPoints: 5,
      points: qtyPoints,
      detail: `Còn ${available.toLocaleString("vi-VN")} / ${rfq.quantityKg.toLocaleString("vi-VN")} kg cần mua.`,
    },
  ]

  return {
    listingId: item.listingId,
    listingVersionToken:
      item.versionToken ?? `live-${item.listingId.slice(0, 8)}`,
    sellerOrganizationId:
      item.sellerId ?? "00000000-0000-4000-8000-000000000201",
    sellerOrganizationName: item.sellerName ?? "Bên bán trên sàn",
    listing: {
      productName: item.productName,
      coffeeType: rfq.coffeeType,
      coverImageUrl: null,
      askingUnitPrice: Number.isFinite(price) ? price.toFixed(2) : "120000.00",
      quantityAvailable: available,
      minOrderQuantity: minOrder,
      estimatedAvailabilityDate: null,
      plotProvinceCodes: item.regionText ? [item.regionText] : [],
      eudrStatus: "PASS",
    },
    sellerReputation: item.sellerReputation ?? null,
    score: total.toFixed(2),
    displayScore: Math.round(total * 10) / 10,
    criteria,
    rfqVersion: rfq.version,
    introducedAutomatically: false,
    conversationId: null,
  }
}

async function fetchLiveListingMatches(
  request: Request,
  rfq: RfqResponse
): Promise<RfqMatchItem[] | null> {
  if (typeof window === "undefined" || import.meta.env.MODE === "test") {
    return null
  }
  try {
    const reqUrl = new URL(request.url)
    const listingsUrl = `${reqUrl.origin}/api/v1/listings?page=0&size=20`
    const headers = new Headers()
    const auth = request.headers.get("Authorization")
    if (auth) headers.set("Authorization", auth)
    const res = await fetch(bypass(new Request(listingsUrl, { headers })))
    if (!res.ok) return null
    const json = (await res.json()) as { content?: LiveListingItem[] }
    const liveItems = Array.isArray(json.content) ? json.content : []
    const scored = liveItems
      .map((item) => scoreLiveListing(rfq, item))
      .filter((m): m is RfqMatchItem => m !== null && m.displayScore >= 75)
      .sort((a, b) => Number(b.score) - Number(a.score))
    return scored.length > 0 ? scored : null
  } catch {
    return null
  }
}

export const rfqHandlers = [
  // TODO(api): rfq-service (listMyRfqs)
  http.get("*/api/v1/rfqs", ({ request }) => {
    const url = new URL(request.url)
    const status = url.searchParams.get("status")
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    const filtered = status
      ? rfqStore.filter((item) => item.status === status)
      : rfqStore
    const content = filtered.slice(page * size, (page + 1) * size)
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.max(1, Math.ceil(filtered.length / size)),
    })
  }),

  // TODO(api): rfq-service (createRfq)
  http.post("*/api/v1/rfqs", async ({ request }) => {
    const body = (await request.json()) as RfqInput
    const now = new Date().toISOString()
    const created: RfqResponse = {
      rfqId: crypto.randomUUID(),
      buyerOrganizationId: BUYER_ORG_ID,
      createdByUserId: BUYER_USER_ID,
      coffeeType: body.coffeeType,
      maxMoisturePercent: body.maxMoisturePercent,
      maxForeignMatterPercent: body.maxForeignMatterPercent,
      maxBlackBrokenBeansPercent: body.maxBlackBrokenBeansPercent,
      quantityKg: body.quantityKg,
      priceCeiling: body.priceCeiling,
      sourceProvinceCodes: body.sourceProvinceCodes ?? [],
      needByDate: body.needByDate,
      requireEudrPass: body.requireEudrPass ?? false,
      expiresAt: body.expiresAt ?? null,
      note: body.note ?? null,
      status: "DRAFT",
      closeReason: null,
      version: 1,
      offeredQuantityKg: 0,
      signedQuantityKg: 0,
      overOffered: false,
      autoIntroductionEnabled: false,
      copiedFromRfqId: null,
      createdAt: now,
      publishedAt: null,
      updatedAt: now,
      closedAt: null,
    }
    rfqStore = [created, ...rfqStore]
    return HttpResponse.json(created, { status: 201 })
  }),

  // TODO(api): rfq-service (getRfq)
  http.get("*/api/v1/rfqs/:rfqId", ({ params }) => {
    const found = rfqStore.find((item) => item.rfqId === params.rfqId)
    if (!found) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "RFQ_NOT_FOUND",
          message: "Không tìm thấy yêu cầu báo giá.",
          path: `/api/v1/rfqs/${String(params.rfqId)}`,
          traceId: "mock-trace",
        },
        { status: 404 }
      )
    }
    return HttpResponse.json(found)
  }),

  // TODO(api): rfq-service (updateRfq)
  http.put("*/api/v1/rfqs/:rfqId", async ({ params, request }) => {
    const index = rfqStore.findIndex((item) => item.rfqId === params.rfqId)
    if (index === -1) {
      return HttpResponse.json({ code: "RFQ_NOT_FOUND" }, { status: 404 })
    }
    const current = rfqStore[index]!
    const body = (await request.json()) as RfqInput
    if (current.status === "CLOSED") {
      return HttpResponse.json(
        {
          code: "RFQ_CLOSED",
          message: "Yêu cầu báo giá đã đóng không thể chỉnh sửa.",
        },
        { status: 409 }
      )
    }
    const updated: RfqResponse = {
      ...current,
      ...body,
      coffeeType:
        current.status === "OPEN" ? current.coffeeType : body.coffeeType,
      sourceProvinceCodes: body.sourceProvinceCodes ?? [],
      requireEudrPass: body.requireEudrPass ?? false,
      version: current.status === "OPEN" ? current.version + 1 : current.version,
      overOffered:
        current.offeredQuantityKg + current.signedQuantityKg > body.quantityKg,
      updatedAt: new Date().toISOString(),
    }
    rfqStore[index] = updated
    return HttpResponse.json(updated)
  }),

  // TODO(api): rfq-service (publishRfq)
  http.post("*/api/v1/rfqs/:rfqId/publish", ({ params }) => {
    const index = rfqStore.findIndex((item) => item.rfqId === params.rfqId)
    if (index === -1) {
      return HttpResponse.json({ code: "RFQ_NOT_FOUND" }, { status: 404 })
    }
    const current = rfqStore[index]!
    const now = new Date()
    const updated: RfqResponse = {
      ...current,
      status: "OPEN",
      publishedAt: now.toISOString(),
      expiresAt:
        current.expiresAt ??
        new Date(now.getTime() + 14 * 86_400_000).toISOString(),
      updatedAt: now.toISOString(),
    }
    rfqStore[index] = updated
    return HttpResponse.json(updated)
  }),

  // TODO(api): rfq-service (closeRfq)
  http.post("*/api/v1/rfqs/:rfqId/close", ({ params }) => {
    const index = rfqStore.findIndex((item) => item.rfqId === params.rfqId)
    if (index === -1) {
      return HttpResponse.json({ code: "RFQ_NOT_FOUND" }, { status: 404 })
    }
    const current = rfqStore[index]!
    const now = new Date().toISOString()
    rfqStore[index] = {
      ...current,
      status: "CLOSED",
      closeReason: "BUYER_CLOSED",
      closedAt: now,
      updatedAt: now,
    }
    return new HttpResponse(null, { status: 204 })
  }),

  // TODO(api): rfq-service (copyRfq)
  http.post("*/api/v1/rfqs/:rfqId/copy", ({ params }) => {
    const current = rfqStore.find((item) => item.rfqId === params.rfqId)
    if (!current) {
      return HttpResponse.json({ code: "RFQ_NOT_FOUND" }, { status: 404 })
    }
    const now = new Date().toISOString()
    const copied: RfqResponse = {
      ...current,
      rfqId: crypto.randomUUID(),
      status: "DRAFT",
      closeReason: null,
      version: 1,
      offeredQuantityKg: 0,
      signedQuantityKg: 0,
      overOffered: false,
      copiedFromRfqId: current.rfqId,
      createdAt: now,
      publishedAt: null,
      updatedAt: now,
      closedAt: null,
    }
    rfqStore = [copied, ...rfqStore]
    return HttpResponse.json(copied, { status: 201 })
  }),

  // TODO(api): rfq-service (listRfqMatches)
  http.get("*/api/v1/rfqs/:rfqId/matches", async ({ params, request }) => {
    const found = rfqStore.find((item) => item.rfqId === params.rfqId)
    if (!found) {
      return HttpResponse.json({ code: "RFQ_NOT_FOUND" }, { status: 404 })
    }
    const url = new URL(request.url)
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    const liveMatches = await fetchLiveListingMatches(request, found)
    const matched =
      liveMatches ??
      SAMPLE_MATCHES.filter(
        (item) => item.listing.coffeeType === found.coffeeType
      ).map((item) => ({ ...item, rfqVersion: found.version }))
    return HttpResponse.json({
      content: matched.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: matched.length,
      totalPages: Math.max(1, Math.ceil(matched.length / size)),
    })
  }),
]
