import { bypass, http, HttpResponse } from "msw"
import type {
  Conversation,
  ConversationMessage,
  SendMessageInput,
} from "@/features/conversations"

/**
 * TODO(api): conversation-service
 * Planned endpoints in supplementary-services-api.yaml (D131).
 * Remove once conversation-service ships and is routed through api-gateway.
 */

const BUYER_ORG = "00000000-0000-4000-8000-000000000101"
const SELLER_ORG_1 = "00000000-0000-4000-8000-000000000201"
const SELLER_ORG_2 = "00000000-0000-4000-8000-000000000202"
const BUYER_USER = "00000000-0000-4000-8000-000000000001"
const SELLER_USER_1 = "00000000-0000-4000-8000-000000000002"

const CONV_1_ID = "91000000-0000-4000-8000-000000000001"
const CONV_2_ID = "91000000-0000-4000-8000-000000000002"
const RFQ_1_ID = "71000000-0000-4000-8000-000000000001"
const LISTING_1_ID = "81000000-0000-4000-8000-000000000001"

const fakeHash = (n: number) =>
  `${String(n).padStart(4, "0")}${"a".repeat(60)}`.slice(0, 64)

function initialConversations(): Conversation[] {
  const now = Date.now()
  return [
    {
      conversationId: CONV_1_ID,
      buyerOrganizationId: BUYER_ORG,
      buyerOrganizationName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      sellerOrganizationId: SELLER_ORG_1,
      sellerOrganizationName: "HTX Nông nghiệp Ea Tu",
      kind: "RFQ",
      rfqId: RFQ_1_ID,
      rfqSummary: {
        rfqId: RFQ_1_ID,
        version: 2,
        coffeeType: "ROBUSTA",
        maxMoisturePercent: 12.5,
        maxForeignMatterPercent: 0.5,
        maxBlackBrokenBeansPercent: 2,
        quantityKg: 20_000,
        priceCeiling: "120000.00",
        sourceProvinceCodes: ["DAK_LAK", "DAK_NONG"],
        needByDate: new Date(now + 25 * 86_400_000).toISOString().slice(0, 10),
        requireEudrPass: true,
        status: "OPEN",
        updatedAt: new Date(now - 6 * 3_600_000).toISOString(),
      },
      rfqUpdatedSinceLastRead: false,
      contractId: null,
      status: "OPEN",
      sellerVisible: true,
      lastMessagePreview: null,
      lastMessageAt: new Date(now - 20 * 60_000).toISOString(),
      unread: 1,
      bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực",
    },
    {
      conversationId: CONV_2_ID,
      buyerOrganizationId: BUYER_ORG,
      buyerOrganizationName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      sellerOrganizationId: SELLER_ORG_2,
      sellerOrganizationName: "Hộ KD Cà phê Cư M’gar",
      kind: "CONTRACT",
      rfqId: null,
      rfqSummary: null,
      rfqUpdatedSinceLastRead: false,
      contractId: "44444444-4444-4444-8444-444444444444",
      status: "OPEN",
      sellerVisible: true,
      lastMessagePreview: null,
      lastMessageAt: new Date(now - 5 * 3_600_000).toISOString(),
      unread: 0,
      bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực",
    },
  ]
}

function initialMessages(): Record<string, ConversationMessage[]> {
  const now = Date.now()
  return {
    [CONV_1_ID]: [
      {
        messageId: "92000000-0000-4000-8000-000000000001",
        conversationId: CONV_1_ID,
        sequence: 1,
        type: "AUTO_INTRODUCTION",
        senderUserId: null,
        senderDisplayName: "Hệ thống AgriContract",
        senderOrganizationId: null,
        text: "Nguồn hàng Robusta sàn 18 Đắk Lắk của HTX Nông nghiệp Ea Tu đạt 95,8/100 điểm phù hợp với yêu cầu báo giá của bạn.",
        listingId: LISTING_1_ID,
        listingSummary: null,
        rfqVersion: 2,
        matchScore: 95.8,
        systemEvent: null,
        contractId: null,
        contentHash: fakeHash(1),
        createdAt: new Date(now - 3 * 3_600_000).toISOString(),
      },
      {
        messageId: "92000000-0000-4000-8000-000000000002",
        conversationId: CONV_1_ID,
        sequence: 2,
        type: "TEXT",
        senderUserId: BUYER_USER,
        senderDisplayName: "Nguyễn Minh Tuấn (Bên mua)",
        senderOrganizationId: BUYER_ORG,
        text: "Chào HTX, bên mình cần giao 15 tấn Robusta sàn 18 chia 2 đợt trong tháng này. Lô hiện tại độ ẩm đo thực tế khoảng bao nhiêu %?",
        listingId: null,
        listingSummary: null,
        rfqVersion: null,
        matchScore: null,
        systemEvent: null,
        contractId: null,
        contentHash: fakeHash(2),
        createdAt: new Date(now - 90 * 60_000).toISOString(),
      },
      {
        messageId: "92000000-0000-4000-8000-000000000003",
        conversationId: CONV_1_ID,
        sequence: 3,
        type: "TEXT",
        senderUserId: SELLER_USER_1,
        senderDisplayName: "Y Blin Niê (HTX Ea Tu)",
        senderOrganizationId: SELLER_ORG_1,
        text: "Chào anh, lô sàn 18 kho Ea Tu vừa đo sáng nay độ ẩm 12,0 %, tạp chất 0,3 %. Bên em sẵn hàng xuất đợt 1 tuần sau nhé.",
        listingId: null,
        listingSummary: null,
        rfqVersion: null,
        matchScore: null,
        systemEvent: null,
        contractId: null,
        contentHash: fakeHash(3),
        createdAt: new Date(now - 20 * 60_000).toISOString(),
      },
    ],
    [CONV_2_ID]: [
      {
        messageId: "92000000-0000-4000-8000-000000000101",
        conversationId: CONV_2_ID,
        sequence: 1,
        type: "SYSTEM",
        senderUserId: null,
        senderDisplayName: "Hệ thống AgriContract",
        senderOrganizationId: null,
        text: null,
        listingId: null,
        listingSummary: null,
        rfqVersion: null,
        matchScore: null,
        systemEvent: "OFFER_SENT",
        contractId: "44444444-4444-4444-8444-444444444444",
        contentHash: fakeHash(101),
        createdAt: new Date(now - 8 * 3_600_000).toISOString(),
      },
      {
        messageId: "92000000-0000-4000-8000-000000000102",
        conversationId: CONV_2_ID,
        sequence: 2,
        type: "SYSTEM",
        senderUserId: null,
        senderDisplayName: "Hệ thống AgriContract",
        senderOrganizationId: null,
        text: null,
        listingId: null,
        listingSummary: null,
        rfqVersion: null,
        matchScore: null,
        systemEvent: "CONTRACT_SIGNED",
        contractId: "44444444-4444-4444-8444-444444444444",
        contentHash: fakeHash(102),
        createdAt: new Date(now - 5 * 3_600_000).toISOString(),
      },
    ],
  }
}

let conversationsStore: Conversation[] = initialConversations()
let messagesStore: Record<string, ConversationMessage[]> = initialMessages()

let liveContractsSynced = false

export function resetConversationMockStore() {
  conversationsStore = initialConversations()
  messagesStore = initialMessages()
  liveContractsSynced = false
}

async function syncLiveContractIntoConversation(request: Request) {
  if (
    liveContractsSynced ||
    typeof window === "undefined" ||
    import.meta.env.MODE === "test"
  ) {
    return
  }
  liveContractsSynced = true
  try {
    const reqUrl = new URL(request.url)
    const headers = new Headers()
    const auth = request.headers.get("Authorization")
    if (auth) headers.set("Authorization", auth)
    const res = await fetch(
      bypass(new Request(`${reqUrl.origin}/api/v1/contracts?page=0&size=5`, { headers }))
    )
    if (!res.ok) return
    const json = (await res.json()) as {
      content?: { contractId?: string; sellerOrgName?: string; buyerOrgName?: string }[]
    }
    const first = json.content?.[0]
    if (!first?.contractId) return
    const idx = conversationsStore.findIndex((c) => c.conversationId === CONV_2_ID)
    if (idx !== -1) {
      conversationsStore[idx] = {
        ...conversationsStore[idx]!,
        kind: "CONTRACT",
        contractId: first.contractId,
        rfqSummary: null,
        sellerOrganizationName:
          first.sellerOrgName ?? conversationsStore[idx]!.sellerOrganizationName,
        buyerOrganizationName:
          first.buyerOrgName ?? conversationsStore[idx]!.buyerOrganizationName,
      }
      messagesStore[CONV_2_ID] = (messagesStore[CONV_2_ID] ?? []).map((m) =>
        m.contractId ? { ...m, contractId: first.contractId! } : m
      )
    }
  } catch {
    /* Keep fixture fallback when gateway is offline. */
  }
}

export const conversationHandlers = [
  // TODO(api): conversation-service (listMyConversations)
  http.get("*/api/v1/conversations", async ({ request }) => {
    await syncLiveContractIntoConversation(request)
    const url = new URL(request.url)
    const rfqId = url.searchParams.get("rfqId")
    const contractId = url.searchParams.get("contractId")
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    let list = conversationsStore
    if (rfqId) list = list.filter((c) => c.rfqId === rfqId)
    if (contractId) list = list.filter((c) => c.contractId === contractId)
    return HttpResponse.json({
      content: list.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: list.length,
      totalPages: Math.max(1, Math.ceil(list.length / size)),
    })
  }),

  // TODO(api): conversation-service (countMyUnreadMessages)
  http.get("*/api/v1/conversations/unread-count", () => {
    const unread = conversationsStore.reduce((sum, c) => sum + c.unread, 0)
    return HttpResponse.json({ unread })
  }),

  // TODO(api): conversation-service (openRfqConversation)
  http.post("*/api/v1/conversations", async ({ request }) => {
    const body = (await request.json()) as { rfqId: string; listingId: string }
    const existing = conversationsStore.find((c) => c.rfqId === body.rfqId)
    if (existing) return HttpResponse.json(existing, { status: 200 })

    const id = crypto.randomUUID()
    const now = new Date().toISOString()
    const created: Conversation = {
      conversationId: id,
      buyerOrganizationId: BUYER_ORG,
      buyerOrganizationName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      sellerOrganizationId: SELLER_ORG_2,
      sellerOrganizationName: "Hộ KD Cà phê Cư M’gar",
      kind: "RFQ",
      rfqId: body.rfqId,
      rfqSummary: null,
      rfqUpdatedSinceLastRead: false,
      contractId: null,
      status: "OPEN",
      sellerVisible: false,
      lastMessagePreview: null,
      lastMessageAt: now,
      unread: 0,
      bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực",
    }
    conversationsStore = [created, ...conversationsStore]
    messagesStore[id] = [
      {
        messageId: crypto.randomUUID(),
        conversationId: id,
        sequence: 1,
        type: "LISTING_CARD",
        senderUserId: null,
        senderDisplayName: "Hệ thống AgriContract",
        senderOrganizationId: null,
        text: "Mở trao đổi từ tin bán phù hợp yêu cầu báo giá.",
        listingId: body.listingId,
        listingSummary: null,
        rfqVersion: 1,
        matchScore: null,
        systemEvent: null,
        contractId: null,
        contentHash: fakeHash(Date.now() % 9999),
        createdAt: now,
      },
    ]
    return HttpResponse.json(created, { status: 201 })
  }),

  // TODO(api): conversation-service (getConversation)
  http.get("*/api/v1/conversations/:conversationId", ({ params }) => {
    const found = conversationsStore.find(
      (c) => c.conversationId === params.conversationId
    )
    if (!found) {
      return HttpResponse.json(
        { code: "CONVERSATION_NOT_FOUND", message: "Không tìm thấy cuộc trao đổi." },
        { status: 404 }
      )
    }
    return HttpResponse.json(found)
  }),

  // TODO(api): conversation-service (listConversationMessages)
  http.get("*/api/v1/conversations/:conversationId/messages", ({ params, request }) => {
    const id = String(params.conversationId)
    const all = messagesStore[id]
    if (!all) {
      return HttpResponse.json(
        { code: "CONVERSATION_NOT_FOUND", message: "Không tìm thấy cuộc trao đổi." },
        { status: 404 }
      )
    }
    const url = new URL(request.url)
    const afterSeq = url.searchParams.get("afterSequence")
    const beforeSeq = url.searchParams.get("beforeSequence")
    const limit = Number(url.searchParams.get("limit") ?? 50)
    let slice = all
    if (afterSeq) slice = slice.filter((m) => m.sequence > Number(afterSeq))
    if (beforeSeq) slice = slice.filter((m) => m.sequence < Number(beforeSeq))
    return HttpResponse.json(slice.slice(-limit))
  }),

  // TODO(api): conversation-service (sendConversationMessage)
  http.post("*/api/v1/conversations/:conversationId/messages", async ({ params, request }) => {
    const id = String(params.conversationId)
    const convIndex = conversationsStore.findIndex((c) => c.conversationId === id)
    if (convIndex === -1) {
      return HttpResponse.json({ code: "CONVERSATION_NOT_FOUND" }, { status: 404 })
    }
    const conv = conversationsStore[convIndex]!
    if (conv.status === "READ_ONLY") {
      return HttpResponse.json(
        { code: "CONVERSATION_READ_ONLY", message: "Cuộc trao đổi đã ở chế độ chỉ đọc." },
        { status: 409 }
      )
    }
    const body = (await request.json()) as SendMessageInput
    const list = messagesStore[id] ?? []
    const nextSeq = (list[list.length - 1]?.sequence ?? 0) + 1
    const now = new Date().toISOString()
    const created: ConversationMessage = {
      messageId: crypto.randomUUID(),
      conversationId: id,
      sequence: nextSeq,
      type: body.type,
      senderUserId: BUYER_USER,
      senderDisplayName: "Bạn",
      senderOrganizationId: BUYER_ORG,
      text: body.type === "TEXT" ? body.text : null,
      listingId: body.type === "LISTING_CARD" ? body.listingId : null,
      listingSummary: null,
      rfqVersion: null,
      matchScore: null,
      systemEvent: null,
      contractId: null,
      contentHash: fakeHash(nextSeq + 500),
      createdAt: now,
    }
    messagesStore[id] = [...list, created]
    conversationsStore[convIndex] = {
      ...conv,
      sellerVisible: true,
      lastMessageAt: now,
    }
    return HttpResponse.json(created, { status: 201 })
  }),

  // TODO(api): conversation-service (markConversationRead)
  http.post("*/api/v1/conversations/:conversationId/read", ({ params }) => {
    const id = String(params.conversationId)
    const idx = conversationsStore.findIndex((c) => c.conversationId === id)
    if (idx !== -1) {
      conversationsStore[idx] = {
        ...conversationsStore[idx]!,
        unread: 0,
        rfqUpdatedSinceLastRead: false,
      }
    }
    return new HttpResponse(null, { status: 204 })
  }),

  // TODO(api): conversation-service (readConversationForDispute)
  http.get("*/api/v1/admin/conversations/:conversationId/messages", ({ params }) => {
    const id = String(params.conversationId)
    return HttpResponse.json(messagesStore[id] ?? [])
  }),
]
