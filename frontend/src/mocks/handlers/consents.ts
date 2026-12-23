import { http, HttpResponse } from "msw"
import type {
  ActionConsentStatement,
  ConsentChangeRequest,
  ConsentCode,
  ConsentRecord,
  ConsentState,
  ConsentStatement,
} from "@/features/consents"
import { SERVER_ACTION_STATEMENTS } from "../fixtures/action-statements"

const MOCK_ACTOR_ID = "11111111-1111-4111-8111-111111111111"
const MOCK_ORG_ID = "22222222-2222-4222-8222-222222222222"

const STATEMENTS: Record<ConsentCode, ConsentStatement> = {
  TERMS_OF_USE: {
    code: "TERMS_OF_USE",
    scopeType: "PLATFORM",
    statementVersion: "2026.12",
    statementHash:
      "a1b2c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0",
    text: "Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng nền tảng AgriContract, bao gồm quy chế giao dịch cà phê theo hợp đồng, cơ chế ký quỹ trung gian, quy trình giám định độc lập khi có bất đồng và nguyên tắc lưu trữ bằng chứng bất biến.",
    documentUrl: "/terms",
  },
  TAX_LOOKUP: {
    code: "TAX_LOOKUP",
    scopeType: "ORGANIZATION_APPLICATION",
    statementVersion: "2026.12",
    statementHash:
      "b2c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0a1",
    text: "Tôi đồng ý cho AgriContract đối chiếu mã số thuế của tổ chức với dữ liệu công khai từ cổng thông tin cơ quan thuế nhằm phục vụ thẩm định hồ sơ pháp lý.",
    documentUrl: null,
  },
  RFQ_AUTO_INTRODUCTION: {
    code: "RFQ_AUTO_INTRODUCTION",
    scopeType: "PLATFORM",
    statementVersion: "2026.12",
    statementHash:
      "c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0a1b2",
    text: "Tôi đồng ý cho phép nền tảng tự động giới thiệu các nhà cung cấp phù hợp với nhu cầu mua (RFQ) đã đăng của tổ chức.",
    documentUrl: null,
  },
  LISTING_AUTO_INTRODUCTION: {
    code: "LISTING_AUTO_INTRODUCTION",
    scopeType: "PLATFORM",
    statementVersion: "2026.12",
    statementHash:
      "d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0a1b2c3",
    text: "Tôi đồng ý cho phép nền tảng tự động giới thiệu tin mở bán của tổ chức tới các bên mua có nhu cầu phù hợp.",
    documentUrl: null,
  },
  SHARE_ORIGINAL_DOCUMENTS: {
    code: "SHARE_ORIGINAL_DOCUMENTS",
    scopeType: "CONTRACT",
    statementVersion: "2026.12",
    statementHash:
      "e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0a1b2c3d4",
    text: "Tôi đồng ý cho phép tạo gói bổ sung chứa bản gốc giấy tờ pháp lý vùng trồng khi bên mua gửi yêu cầu trong gói bằng chứng EUDR của hợp đồng.",
    documentUrl: null,
  },
}

const ACTION_STATEMENTS: ActionConsentStatement[] = [
  ...SERVER_ACTION_STATEMENTS,
  {
    code: "PROPOSE_MUTUAL_TERMINATION_AS_BUYER",
    actionType: "PROPOSE_MUTUAL_TERMINATION",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận gửi đề nghị chấm dứt hợp đồng theo thoả thuận. Đề nghị có hiệu lực 3 ngày làm việc; nếu hai bên đồng thuận, tiền cọc và tiền các đợt chưa cân hàng sẽ hoàn về đúng chủ sở hữu và không áp dụng phạt vi phạm.",
    templateHash:
      "1029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
  {
    code: "PROPOSE_MUTUAL_TERMINATION_AS_SELLER",
    actionType: "PROPOSE_MUTUAL_TERMINATION",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận gửi đề nghị chấm dứt hợp đồng theo thoả thuận. Đề nghị có hiệu lực 3 ngày làm việc; nếu hai bên đồng thuận, tiền cọc và tiền các đợt chưa cân hàng sẽ hoàn về đúng chủ sở hữu và không áp dụng phạt vi phạm.",
    templateHash:
      "2029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
  {
    code: "CONFIRM_MUTUAL_TERMINATION_AS_BUYER",
    actionType: "CONFIRM_MUTUAL_TERMINATION",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận đồng ý chấm dứt hợp đồng theo thoả thuận trên đúng phiên bản điều khoản đang hiệu lực. Hợp đồng sẽ dừng toàn bộ nghĩa vụ còn lại, hoàn cọc về đúng chủ sở hữu và hoàn tiền các đợt chưa giao về bên mua.",
    templateHash:
      "3029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
  {
    code: "CONFIRM_MUTUAL_TERMINATION_AS_SELLER",
    actionType: "CONFIRM_MUTUAL_TERMINATION",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận đồng ý chấm dứt hợp đồng theo thoả thuận trên đúng phiên bản điều khoản đang hiệu lực. Hợp đồng sẽ dừng toàn bộ nghĩa vụ còn lại, hoàn cọc về đúng chủ sở hữu và hoàn tiền các đợt chưa giao về bên mua.",
    templateHash:
      "4029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
  {
    code: "TERMINATE_FOR_BREACH_AS_BUYER",
    actionType: "TERMINATE_FOR_BREACH",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận thực hiện quyền chấm dứt hợp đồng do vi phạm căn cứ quyết định quy lỗi đã chốt cuối. Bên vi phạm mất toàn bộ tiền cọc, chịu chế tài theo hợp đồng và bị khoá uy tín theo quy định.",
    templateHash:
      "5029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
  {
    code: "TERMINATE_FOR_BREACH_AS_SELLER",
    actionType: "TERMINATE_FOR_BREACH",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận thực hiện quyền chấm dứt hợp đồng do vi phạm căn cứ quyết định quy lỗi đã chốt cuối. Bên vi phạm mất toàn bộ tiền cọc, chịu chế tài theo hợp đồng và bị khoá uy tín theo quy định.",
    templateHash:
      "6029384756abcdef1029384756abcdef1029384756abcdef1029384756abcdef",
  },
]

function initialConsentStates(): ConsentState[] {
  return [
    {
      code: "TERMS_OF_USE",
      scopeType: "PLATFORM",
      scopeId: "platform",
      granted: true,
      consentRecordId: "c1000000-0000-4000-8000-000000000001",
      statementVersion: "2026.12",
      organizationId: MOCK_ORG_ID,
      changedAt: "2026-11-20T08:00:00Z",
      changedByUserId: MOCK_ACTOR_ID,
    },
    {
      code: "TAX_LOOKUP",
      scopeType: "ORGANIZATION_APPLICATION",
      scopeId: "6001248932",
      granted: true,
      consentRecordId: "c1000000-0000-4000-8000-000000000002",
      statementVersion: "2026.12",
      organizationId: MOCK_ORG_ID,
      changedAt: "2026-11-20T08:05:00Z",
      changedByUserId: MOCK_ACTOR_ID,
    },
    {
      code: "RFQ_AUTO_INTRODUCTION",
      scopeType: "PLATFORM",
      scopeId: "platform",
      granted: true,
      consentRecordId: "c1000000-0000-4000-8000-000000000003",
      statementVersion: "2026.12",
      organizationId: MOCK_ORG_ID,
      changedAt: "2026-11-25T03:30:00Z",
      changedByUserId: MOCK_ACTOR_ID,
    },
    {
      code: "LISTING_AUTO_INTRODUCTION",
      scopeType: "PLATFORM",
      scopeId: "platform",
      granted: false,
      consentRecordId: null,
      statementVersion: null,
      organizationId: MOCK_ORG_ID,
      changedAt: null,
      changedByUserId: null,
    },
  ]
}

function initialConsentHistory(): ConsentRecord[] {
  return [
    {
      consentRecordId: "c1000000-0000-4000-8000-000000000003",
      code: "RFQ_AUTO_INTRODUCTION",
      scopeType: "PLATFORM",
      scopeId: "platform",
      action: "GRANTED",
      statementVersion: "2026.12",
      statementHash: STATEMENTS.RFQ_AUTO_INTRODUCTION.statementHash,
      actorUserId: MOCK_ACTOR_ID,
      organizationId: MOCK_ORG_ID,
      recordedAt: "2026-11-25T03:30:00Z",
    },
    {
      consentRecordId: "c1000000-0000-4000-8000-000000000002",
      code: "TAX_LOOKUP",
      scopeType: "ORGANIZATION_APPLICATION",
      scopeId: "6001248932",
      action: "GRANTED",
      statementVersion: "2026.12",
      statementHash: STATEMENTS.TAX_LOOKUP.statementHash,
      actorUserId: MOCK_ACTOR_ID,
      organizationId: MOCK_ORG_ID,
      recordedAt: "2026-11-20T08:05:00Z",
    },
    {
      consentRecordId: "c1000000-0000-4000-8000-000000000001",
      code: "TERMS_OF_USE",
      scopeType: "PLATFORM",
      scopeId: "platform",
      action: "GRANTED",
      statementVersion: "2026.12",
      statementHash: STATEMENTS.TERMS_OF_USE.statementHash,
      actorUserId: MOCK_ACTOR_ID,
      organizationId: MOCK_ORG_ID,
      recordedAt: "2026-11-20T08:00:00Z",
    },
  ]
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

export const consentHandlers = [
  // TODO(api): consent-ledger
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

  // TODO(api): consent-ledger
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

  // TODO(api): consent-ledger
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
          code: "TERMS_OF_USE_CANNOT_BE_WITHDRAWN",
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
          code: "CONSENT_STATEMENT_OUTDATED",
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
      organizationId: MOCK_ORG_ID,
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
      organizationId: MOCK_ORG_ID,
      recordedAt: now,
    })

    return HttpResponse.json(nextState)
  }),

  // TODO(api): consent-ledger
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

  http.get("*/api/v1/contracts/consent-statements", ({ request }) => {
    const url = new URL(request.url)
    const action = url.searchParams.get("action")
    const filtered = action
      ? ACTION_STATEMENTS.filter((item) => item.actionType === action)
      : ACTION_STATEMENTS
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
