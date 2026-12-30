import { http, HttpResponse } from "msw"
import type {
  ConsentChangeRequest,
  ConsentCode,
  ConsentRecord,
  ConsentState,
  ConsentStatement,
} from "@/features/consents"
import { SERVER_ACTION_STATEMENTS } from "../fixtures/action-statements"
import { TERMS_OF_USE_STATEMENT } from "../fixtures/terms-of-use"

const MOCK_ACTOR_ID = "11111111-1111-4111-8111-111111111111"
const MOCK_ORG_ID = "22222222-2222-4222-8222-222222222222"
const MOCK_RFQ_ID = "33333333-3333-4333-8333-333333333333"
const MOCK_LISTING_ID = "44444444-4444-4444-8444-444444444444"

/** The wording served by user-service (consent-statements.json). */
const STATEMENTS: Record<ConsentCode, ConsentStatement> = {
  TERMS_OF_USE: TERMS_OF_USE_STATEMENT,
  TAX_LOOKUP: {
    code: "TAX_LOOKUP",
    scopeType: "ORGANIZATION_APPLICATION",
    statementVersion: "1.0",
    statementHash:
      "22c61e424951ab070f9cd09d0d1cc856cb708a5d0cb2ef53d4f100d2ca5e0c01",
    text: "Tôi đồng ý cho AgriContract gửi mã số thuế của tổ chức tới dịch vụ tra cứu doanh nghiệp bên ngoài (VietQR/Casso) để đối chiếu tên, địa chỉ và trạng thái hoạt động. Kết quả chỉ dùng để thẩm định hồ sơ; nhân viên vận hành vẫn duyệt hồ sơ.",
    documentUrl: null,
  },
  RFQ_AUTO_INTRODUCTION: {
    code: "RFQ_AUTO_INTRODUCTION",
    scopeType: "RFQ",
    statementVersion: "1.0",
    statementHash:
      "f003ee8c1698aa5e7306ba423762f46e9a5f787d17857458e2e875051054da6a",
    text: "Tôi đồng ý cho phép nền tảng tự động giới thiệu các nhà cung cấp phù hợp với nhu cầu mua (RFQ) đã đăng của tổ chức.",
    documentUrl: null,
  },
  LISTING_AUTO_INTRODUCTION: {
    code: "LISTING_AUTO_INTRODUCTION",
    scopeType: "LISTING",
    statementVersion: "1.0",
    statementHash:
      "094683b30ef2198a1e846a5d4761742acfacc49c5398ceed10e92aac8f0f1c5d",
    text: "Tôi đồng ý cho phép nền tảng tự động giới thiệu tin mở bán của tổ chức tới các bên mua có nhu cầu phù hợp.",
    documentUrl: null,
  },
  SHARE_ORIGINAL_DOCUMENTS: {
    code: "SHARE_ORIGINAL_DOCUMENTS",
    scopeType: "CONTRACT",
    statementVersion: "1.0",
    statementHash:
      "1c604f3af760832a5892c7085fe1af6d3e499c5512dbad2bc7107174753e4858",
    text: "Tôi đồng ý cho AgriContract đưa bản gốc giấy tờ pháp lý vùng trồng vào gói bằng chứng EUDR gửi cho bên mua của hợp đồng này, khi bên mua yêu cầu. Tôi cam kết đã được người đứng tên các giấy tờ này đồng ý cho chia sẻ.",
    documentUrl: null,
  },
}

function initialConsentHistory(): ConsentRecord[] {
  const record = (
    id: number,
    code: ConsentCode,
    scopeId: string,
    action: ConsentRecord["action"],
    recordedAt: string
  ): ConsentRecord => ({
    consentRecordId: `c1000000-0000-4000-8000-00000000000${id}`,
    code,
    scopeType: STATEMENTS[code].scopeType,
    scopeId,
    action,
    statementVersion: STATEMENTS[code].statementVersion,
    statementHash: STATEMENTS[code].statementHash,
    actorUserId: MOCK_ACTOR_ID,
    organizationId: consentOrganizationId(code),
    recordedAt,
  })
  return [
    record(4, "LISTING_AUTO_INTRODUCTION", MOCK_LISTING_ID, "WITHDRAWN", "2026-11-26T03:30:00Z"),
    record(3, "RFQ_AUTO_INTRODUCTION", MOCK_RFQ_ID, "GRANTED", "2026-11-25T03:30:00Z"),
    record(2, "TAX_LOOKUP", "6001248932", "GRANTED", "2026-11-20T08:05:00Z"),
    record(1, "TERMS_OF_USE", "platform", "GRANTED", "2026-11-20T08:00:00Z"),
  ]
}

/** Terms of use and the tax lookup are personal, the other codes belong to the organization. */
function consentOrganizationId(code: ConsentCode) {
  return code === "TERMS_OF_USE" || code === "TAX_LOOKUP" ? null : MOCK_ORG_ID
}

function initialConsentStates(): ConsentState[] {
  return initialConsentHistory()
    .reverse()
    .map((record) => ({
      code: record.code,
      scopeType: record.scopeType,
      scopeId: record.scopeId,
      granted: record.action === "GRANTED",
      consentRecordId: record.consentRecordId,
      statementVersion: record.statementVersion,
      organizationId: record.organizationId,
      changedAt: record.recordedAt,
      changedByUserId: record.actorUserId,
    }))
}

let consentStates: ConsentState[] = initialConsentStates()
let consentHistory: ConsentRecord[] = initialConsentHistory()
const pendingTerminationOtps = new Map<
  string,
  { contractId: string; purpose: "CONFIRM_MUTUAL_TERMINATION" | "TERMINATE_FOR_BREACH"; expiresAt: string }
>()

export function resetConsentMocks() {
  consentStates = initialConsentStates()
  consentHistory = initialConsentHistory()
  pendingTerminationOtps.clear()
}

/** Served by user-service (#851); only the offline mock mode answers for it. */
export const consentLedgerHandlers = [
  http.get("*/api/v1/consents/statements/:code", ({ params }) => {
    const code = String(params.code) as ConsentCode
    const statement = STATEMENTS[code]
    if (!statement) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "CONSENT_STATEMENT_NOT_FOUND",
          message: "Không tìm thấy văn bản đồng ý.",
          path: `/api/v1/consents/statements/${code}`,
          traceId: "mock-consent-404",
        },
        { status: 404 }
      )
    }
    return HttpResponse.json(statement)
  }),

  http.get("*/api/v1/consents", ({ request }) => {
    const url = new URL(request.url)
    const code = url.searchParams.get("code")
    const scopeId = url.searchParams.get("scopeId")
    const filtered = consentStates.filter((item) => {
      if (code && item.code !== code) return false
      if (scopeId && item.scopeId !== scopeId) return false
      return true
    })
    return HttpResponse.json(filtered)
  }),

  http.put("*/api/v1/consents", async ({ request }) => {
    const body = (await request.json()) as ConsentChangeRequest
    const statement = STATEMENTS[body.code]
    if (!statement) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 404,
          error: "Not Found",
          code: "CONSENT_STATEMENT_NOT_FOUND",
          message: "Không tìm thấy văn bản đồng ý.",
          path: "/api/v1/consents",
          traceId: "mock-consent-put-404",
        },
        { status: 404 }
      )
    }

    if (body.code === "TERMS_OF_USE" && !body.granted) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 409,
          error: "Conflict",
          code: "CONSENT_NOT_WITHDRAWABLE",
          message: "Không thể rút đồng ý Điều khoản sử dụng khi tài khoản đang hoạt động.",
          path: "/api/v1/consents",
          traceId: "mock-consent-put-409",
        },
        { status: 409 }
      )
    }

    if (
      body.statementVersion !== statement.statementVersion ||
      body.presentedStatementHash !== statement.statementHash
    ) {
      return HttpResponse.json(
        {
          timestamp: new Date().toISOString(),
          status: 409,
          error: "Conflict",
          code:
            body.statementVersion !== statement.statementVersion
              ? "CONSENT_STATEMENT_OUTDATED"
              : "CONSENT_CONTENT_MISMATCH",
          message: "Phiên bản văn bản đồng ý đã thay đổi.",
          path: "/api/v1/consents",
          traceId: "mock-consent-stale-409",
        },
        { status: 409 }
      )
    }

    const now = new Date().toISOString()
    const recordId = crypto.randomUUID()
    const nextState: ConsentState = {
      code: body.code,
      scopeType: body.scopeType,
      scopeId: body.scopeId,
      granted: body.granted,
      consentRecordId: recordId,
      statementVersion: body.statementVersion,
      organizationId: consentOrganizationId(body.code),
      changedAt: now,
      changedByUserId: MOCK_ACTOR_ID,
    }

    const index = consentStates.findIndex(
      (item) =>
        item.code === body.code &&
        item.scopeType === body.scopeType &&
        item.scopeId === body.scopeId
    )
    if (index >= 0) {
      consentStates[index] = nextState
    } else {
      consentStates.push(nextState)
    }

    consentHistory.unshift({
      consentRecordId: recordId,
      code: body.code,
      scopeType: body.scopeType,
      scopeId: body.scopeId,
      action: body.granted ? "GRANTED" : "WITHDRAWN",
      statementVersion: body.statementVersion,
      statementHash: body.presentedStatementHash,
      actorUserId: MOCK_ACTOR_ID,
      organizationId: consentOrganizationId(body.code),
      recordedAt: now,
    })

    return HttpResponse.json(nextState)
  }),

  http.get("*/api/v1/consents/history", ({ request }) => {
    const url = new URL(request.url)
    const code = url.searchParams.get("code")
    const scopeId = url.searchParams.get("scopeId")
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    const filtered = consentHistory.filter((item) => {
      if (code && item.code !== code) return false
      if (scopeId && item.scopeId !== scopeId) return false
      return true
    })
    return HttpResponse.json({
      content: filtered.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: filtered.length,
    })
  }),
]

export const actionConsentHandlers = [
  http.get("*/api/v1/contracts/consent-statements", ({ request }) => {
    const url = new URL(request.url)
    const action = url.searchParams.get("action")
    const filtered = action
      ? SERVER_ACTION_STATEMENTS.filter((item) => item.actionType === action)
      : SERVER_ACTION_STATEMENTS
    return HttpResponse.json(filtered)
  }),

  // TODO(api): d137-termination-otp
  http.post(
    "*/api/v1/contracts/:contractId/termination/mutual/confirm/initiate",
    ({ params }) => {
      const otpId = crypto.randomUUID()
      const expiresAt = new Date(Date.now() + 5 * 60 * 1000).toISOString()
      pendingTerminationOtps.set(otpId, {
        contractId: String(params.contractId),
        purpose: "CONFIRM_MUTUAL_TERMINATION",
        expiresAt,
      })
      return HttpResponse.json({ otpId, expiresAt })
    }
  ),

  // TODO(api): d137-termination-otp
  http.post(
    "*/api/v1/contracts/:contractId/termination/execute/initiate",
    ({ params }) => {
      const otpId = crypto.randomUUID()
      const expiresAt = new Date(Date.now() + 5 * 60 * 1000).toISOString()
      pendingTerminationOtps.set(otpId, {
        contractId: String(params.contractId),
        purpose: "TERMINATE_FOR_BREACH",
        expiresAt,
      })
      return HttpResponse.json({ otpId, expiresAt })
    }
  ),
]

export const consentHandlers = [
  ...consentLedgerHandlers,
  ...actionConsentHandlers,
]
