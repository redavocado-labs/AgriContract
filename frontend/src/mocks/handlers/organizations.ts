import { bypass, http, HttpResponse } from "msw"
import type {
  ManualTaxLookupInput,
  MyOrganization,
  OrgAuthorization,
  OrgInvitation,
  OrgMember,
  OrgReview,
  OrgReviewProposal,
  TaxLookupResult,
} from "@/features/organization/api/organizations"

/**
 * TODO(api): user-service-organizations
 * Planned endpoints in golden-flow-api.yaml (D132, D138).
 * Remove once organization membership & 2-operator review ship in user-service.
 */

const ORG_ID = "00000000-0000-4000-8000-000000000101"

function makeInitialOrg(): MyOrganization {
  return {
    organizationId: ORG_ID,
    legalName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
    taxCode: "0316892451",
    organizationType: "ENTERPRISE",
    tradingRole: "BUYER",
    status: "VERIFIED",
    lockedUntil: null,
    legalRepresentativeName: "Nguyễn Văn Hùng",
    legalRepresentativeHasAccount: true,
    isLegalRepresentative: true,
    myPermissions: ["ADMINISTER", "TRADE", "SIGN"],
    myAuthorizationExpiresAt: null,
    signersInEffect: 2,
    taxVerification: {
      taxCode: "0316892451",
      legalName: "CÔNG TY TNHH XUẤT KHẨU CÀ PHÊ TÂY NGUYÊN",
      internationalName: "TAY NGUYEN COFFEE EXPORT CO., LTD",
      shortName: "TNC EXPORT",
      address: "58 Nguyễn Thị Thập, P. Tân Phú, Quận 7, TP. Hồ Chí Minh",
      taxStatus: "VALID_ACTIVE",
      method: "CASSO",
      expiresAt: new Date(Date.now() + 29 * 86_400_000).toISOString(),
      checkedByOperatorId: null,
      lookupReference: "casso-req-0316892451",
      registryStatusText: "NNT đang hoạt động",
      checkedAt: new Date(Date.now() - 86_400_000).toISOString(),
      source: "Cổng thông tin Cục Thuế",
      sourceUpdatedAt: null,
    },
  }
}

function makeInitialMembers(): OrgMember[] {
  const now = Date.now()
  return [
    {
      userId: "00000000-0000-4000-8000-000000000001",
      displayName: "Nguyễn Văn Hùng",
      email: "buyer1@test.com",
      permissions: ["ADMINISTER", "TRADE", "SIGN"],
      isLegalRepresentative: true,
      authorizationExpiresAt: null,
      suspended: false,
      joinedAt: new Date(now - 90 * 86_400_000).toISOString(),
    },
    {
      userId: "00000000-0000-4000-8000-000000000011",
      displayName: "Trần Thị Minh Thu",
      email: "thu.muahang@taynguyencoffee.vn",
      permissions: ["TRADE", "SIGN"],
      isLegalRepresentative: false,
      authorizationExpiresAt: new Date(now + 180 * 86_400_000).toISOString(),
      suspended: false,
      joinedAt: new Date(now - 30 * 86_400_000).toISOString(),
    },
    {
      userId: "00000000-0000-4000-8000-000000000012",
      displayName: "Lê Hoàng Nam",
      email: "nam.kho@taynguyencoffee.vn",
      permissions: ["TRADE"],
      isLegalRepresentative: false,
      authorizationExpiresAt: null,
      suspended: false,
      joinedAt: new Date(now - 10 * 86_400_000).toISOString(),
    },
  ]
}

function makeInitialInvitations(): OrgInvitation[] {
  return [
    {
      invitationId: "61000000-0000-4000-8000-000000000001",
      organizationId: ORG_ID,
      organizationName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      email: "lan.ketoan@taynguyencoffee.vn",
      permissions: ["TRADE"],
      status: "PENDING",
      expiresAt: new Date(Date.now() + 5 * 86_400_000).toISOString(),
    },
  ]
}

function makeInitialAuthorizations(): OrgAuthorization[] {
  return [
    {
      authorizationId: "62000000-0000-4000-8000-000000000001",
      memberUserId: "00000000-0000-4000-8000-000000000011",
      permissions: ["SIGN"],
      letterNumber: "GUQ-2026/08-TNC",
      status: "ACTIVE",
      expiresAt: new Date(Date.now() + 180 * 86_400_000).toISOString(),
      revokedAt: null,
      revokedBy: null,
    },
  ]
}

function makeInitialReviews(): OrgReview[] {
  const now = Date.now()
  return [
    {
      reviewId: "63000000-0000-4000-8000-000000000001",
      kind: "APPLICATION",
      stage: "WAITING_MAKER",
      taxCode: "6001248932",
      existingOrganizationId: null,
      applicantUserId: "00000000-0000-4000-8000-000000000099",
      submission: null,
      documentIds: ["64000000-0000-4000-8000-000000000001"],
      taxVerification: {
        taxCode: "6001248932",
        legalName: "HỢP TÁC XÃ NÔNG NGHIỆP CÀ PHÊ BUÔN HỒ",
        internationalName: null,
        shortName: "HTX BUÔN HỒ",
        address: "Thị xã Buôn Hồ, Tỉnh Đắk Lắk",
        taxStatus: "VALID_ACTIVE",
        method: "CASSO",
        expiresAt: new Date(now + 29 * 86_400_000).toISOString(),
        checkedByOperatorId: null,
        lookupReference: "casso-req-6001248932",
        registryStatusText: "NNT đang hoạt động",
        checkedAt: new Date(now - 2 * 3_600_000).toISOString(),
        source: "Cổng thông tin Cục Thuế",
        sourceUpdatedAt: null,
      },
      anomalySignals: [],
      makerOperatorId: null,
      proposal: null,
      checkerOperatorId: null,
      createdAt: new Date(now - 3 * 3_600_000).toISOString(),
      decidedAt: null,
    },
    {
      reviewId: "63000000-0000-4000-8000-000000000002",
      kind: "AUTHORIZATION",
      stage: "WAITING_CHECKER",
      taxCode: "0316892451",
      existingOrganizationId: ORG_ID,
      applicantUserId: "00000000-0000-4000-8000-000000000012",
      submission: null,
      documentIds: ["64000000-0000-4000-8000-000000000002"],
      taxVerification: {
        taxCode: "0316892451",
        legalName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
        internationalName: "TAY NGUYEN COFFEE EXPORT CO., LTD",
        shortName: "TNC EXPORT",
        address: "Buôn Ma Thuột, Tỉnh Đắk Lắk",
        taxStatus: "EXPIRED_RECHECK_REQUIRED",
        method: "CASSO",
        expiresAt: new Date(now - 2 * 86_400_000).toISOString(),
        checkedByOperatorId: null,
        lookupReference: "casso-req-old-0316892451",
        registryStatusText: "NNT đang hoạt động",
        checkedAt: new Date(now - 32 * 86_400_000).toISOString(),
        source: "Cổng thông tin Cục Thuế",
        sourceUpdatedAt: null,
      },
      anomalySignals: ["SHARED_CONTACT"],
      makerOperatorId: "99000000-0000-4000-8000-000000000001",
      proposal: {
        outcome: "APPROVE",
        checks: [
          {
            subject: "AUTHORIZATION_SCOPE",
            source: "Giấy uỷ quyền số GUQ-2026/11",
            result: "MATCH",
            checkedAt: new Date(now - 3600_000).toISOString(),
          },
        ],
        requestedDocuments: [],
        reason: "Đã đối chiếu chữ ký đại diện pháp luật và thời hạn 12 tháng.",
      },
      checkerOperatorId: null,
      createdAt: new Date(now - 6 * 3_600_000).toISOString(),
      decidedAt: null,
    },
  ]
}

let orgState: MyOrganization = makeInitialOrg()
let membersState: OrgMember[] = makeInitialMembers()
let invitationsState: OrgInvitation[] = makeInitialInvitations()
let receivedInvitationsState: OrgInvitation[] = []
let authorizationsState: OrgAuthorization[] = makeInitialAuthorizations()
let reviewsState: OrgReview[] = makeInitialReviews()
let syncedProfile = false

export function resetOrganizationMockStore() {
  orgState = makeInitialOrg()
  membersState = makeInitialMembers()
  invitationsState = makeInitialInvitations()
  receivedInvitationsState = []
  authorizationsState = makeInitialAuthorizations()
  reviewsState = makeInitialReviews()
  syncedProfile = false
}

async function syncLiveProfile(request: Request) {
  if (
    syncedProfile ||
    typeof window === "undefined" ||
    import.meta.env.MODE === "test"
  ) {
    return
  }
  syncedProfile = true
  try {
    const reqUrl = new URL(request.url)
    const headers = new Headers()
    const auth = request.headers.get("Authorization")
    if (auth) headers.set("Authorization", auth)
    const res = await fetch(
      bypass(new Request(`${reqUrl.origin}/api/v1/users/me`, { headers }))
    )
    if (!res.ok) return
    const me = (await res.json()) as {
      userId?: string
      organizationName?: string
      role?: "BUYER" | "SELLER"
      email?: string
    }
    if (me.organizationName) {
      orgState = {
        ...orgState,
        legalName: me.organizationName,
        tradingRole: me.role === "SELLER" ? "SELLER" : "BUYER",
      }
      if (membersState[0] && me.userId) {
        membersState[0] = {
          ...membersState[0],
          userId: me.userId,
          email: me.email ?? membersState[0].email,
        }
      }
    }
  } catch {
    /* Fallback to fixture */
  }
}

export const organizationHandlers = [
  // TODO(api): user-service-organizations (lookupTaxCode / Casso)
  http.post("*/api/v1/organizations/tax-lookup", async ({ request }) => {
    const body = (await request.json()) as { taxCode?: string }
    const code = (body.taxCode ?? "").trim()
    const now = new Date().toISOString()
    const expiresAt = new Date(Date.now() + 30 * 86_400_000).toISOString()
    if (code === "0000000000") {
      const invalid: TaxLookupResult = {
        taxCode: code,
        legalName: null,
        internationalName: null,
        shortName: null,
        address: null,
        taxStatus: "INVALID",
        method: "CASSO",
        expiresAt,
        checkedByOperatorId: null,
        lookupReference: `casso-req-${code}`,
        registryStatusText: "Không tìm thấy mã số thuế",
        checkedAt: now,
        source: "Cổng thông tin Cục Thuế",
        sourceUpdatedAt: null,
      }
      return HttpResponse.json(invalid)
    }
    const result: TaxLookupResult = {
      taxCode: code,
      legalName:
        code === "0316892451"
          ? "CÔNG TY TNHH XUẤT KHẨU CÀ PHÊ TÂY NGUYÊN"
          : `DOANH NGHIỆP CÀ PHÊ MST ${code}`,
      internationalName: null,
      shortName: null,
      address: "Buôn Ma Thuột, Tỉnh Đắk Lắk",
      taxStatus: "VALID_ACTIVE",
      method: "CASSO",
      expiresAt,
      checkedByOperatorId: null,
      lookupReference: `casso-req-${code}`,
      registryStatusText: "NNT đang hoạt động",
      checkedAt: now,
      source: "Cổng thông tin Cục Thuế",
      sourceUpdatedAt: null,
    }
    return HttpResponse.json(result)
  }),

  // TODO(api): user-service-organizations (getMyOrganization)
  http.get("*/api/v1/organizations/me", async ({ request }) => {
    await syncLiveProfile(request)
    return HttpResponse.json(orgState)
  }),

  // TODO(api): user-service-organizations (listMyOrganizationMembers)
  http.get("*/api/v1/organizations/me/members", async ({ request }) => {
    await syncLiveProfile(request)
    return HttpResponse.json(membersState)
  }),

  // TODO(api): user-service-organizations (setMemberTradePermission)
  http.put(
    "*/api/v1/organizations/me/members/:userId/trade-permission",
    async ({ params, request }) => {
      const body = (await request.json()) as { granted?: boolean }
      if (typeof body.granted !== "boolean") {
        return HttpResponse.json({ code: "VALIDATION_ERROR" }, { status: 400 })
      }
      membersState = membersState.map((m) => {
        if (m.userId !== params.userId) return m
        const perms = body.granted
          ? Array.from(new Set([...m.permissions, "TRADE" as const]))
          : m.permissions.filter((p) => p !== "TRADE")
        return { ...m, permissions: perms }
      })
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): user-service-organizations (removeOrganizationMember)
  http.delete("*/api/v1/organizations/me/members/:userId", ({ params }) => {
    membersState = membersState.filter((m) => m.userId !== params.userId)
    return new HttpResponse(null, { status: 204 })
  }),

  // TODO(api): user-service-organizations (revokeMemberAuthorization)
  http.post(
    "*/api/v1/organizations/me/members/:userId/authorization/revoke",
    async ({ params, request }) => {
      const body = (await request.json().catch(() => null)) as {
        permissions?: ("SIGN" | "ADMINISTER")[]
        reason?: string | null
      } | null
      if (!body?.permissions || body.permissions.length === 0) {
        return HttpResponse.json({ code: "VALIDATION_ERROR" }, { status: 400 })
      }
      const revoked = new Set(body.permissions)
      const now = new Date().toISOString()
      membersState = membersState.map((m) =>
        m.userId === params.userId
          ? {
              ...m,
              permissions: m.permissions.filter(
                (p) => !revoked.has(p as "SIGN" | "ADMINISTER")
              ),
              authorizationExpiresAt: revoked.has("SIGN")
                ? null
                : m.authorizationExpiresAt,
            }
          : m
      )
      authorizationsState = authorizationsState.map((a) =>
        a.memberUserId === params.userId
          ? {
              ...a,
              status: "REVOKED",
              revokedAt: now,
              revokedBy: "LEGAL_REPRESENTATIVE",
            }
          : a
      )
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): user-service-organizations (listMyOrganizationInvitations)
  http.get("*/api/v1/organizations/me/invitations", () => {
    return HttpResponse.json(invitationsState)
  }),

  // TODO(api): user-service-organizations (inviteOrganizationMember)
  http.post("*/api/v1/organizations/me/invitations", async ({ request }) => {
    const body = (await request.json()) as {
      email: string
      permissions: ("TRADE" | "ADMINISTER")[]
    }
    const created: OrgInvitation = {
      invitationId: crypto.randomUUID(),
      organizationId: orgState.organizationId,
      organizationName: orgState.legalName,
      email: body.email,
      permissions: body.permissions,
      status: "PENDING",
      expiresAt: new Date(Date.now() + 7 * 86_400_000).toISOString(),
    }
    invitationsState = [created, ...invitationsState]
    return HttpResponse.json(created, { status: 201 })
  }),

  // TODO(api): user-service-organizations (cancelOrganizationInvitation)
  http.delete(
    "*/api/v1/organizations/me/invitations/:invitationId",
    ({ params }) => {
      invitationsState = invitationsState.map((inv) =>
        inv.invitationId === params.invitationId
          ? { ...inv, status: "CANCELLED" }
          : inv
      )
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): user-service-organizations (listReceivedOrganizationInvitations)
  http.get("*/api/v1/organizations/invitations/received", () => {
    return HttpResponse.json(receivedInvitationsState)
  }),

  // TODO(api): user-service-organizations (acceptOrganizationInvitation)
  http.post(
    "*/api/v1/organizations/invitations/:invitationId/accept",
    ({ params }) => {
      receivedInvitationsState = receivedInvitationsState.map((inv) =>
        inv.invitationId === params.invitationId
          ? { ...inv, status: "ACCEPTED" }
          : inv
      )
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): user-service-organizations (declineOrganizationInvitation)
  http.post(
    "*/api/v1/organizations/invitations/:invitationId/decline",
    ({ params }) => {
      receivedInvitationsState = receivedInvitationsState.map((inv) =>
        inv.invitationId === params.invitationId
          ? { ...inv, status: "DECLINED" }
          : inv
      )
      return new HttpResponse(null, { status: 204 })
    }
  ),

  // TODO(api): user-service-organizations (listMyOrganizationAuthorizations)
  http.get("*/api/v1/organizations/me/authorizations", () => {
    return HttpResponse.json(authorizationsState)
  }),

  // TODO(api): user-service-organizations (listOrganizationReviews)
  http.get("*/api/v1/admin/organizations/reviews", ({ request }) => {
    const url = new URL(request.url)
    const stage = url.searchParams.get("stage")
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    const filtered = stage
      ? reviewsState.filter((r) => r.stage === stage)
      : reviewsState
    return HttpResponse.json({
      content: filtered.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.max(1, Math.ceil(filtered.length / size)),
    })
  }),

  // TODO(api): user-service-organizations (proposeOrganizationReviewDecision)
  http.post(
    "*/api/v1/admin/organizations/reviews/:reviewId/proposal",
    async ({ params, request }) => {
      const proposal = (await request.json()) as OrgReviewProposal
      const idx = reviewsState.findIndex((r) => r.reviewId === params.reviewId)
      if (idx === -1) {
        return HttpResponse.json({ code: "REVIEW_NOT_FOUND" }, { status: 404 })
      }
      const nextStage =
        proposal.outcome === "REQUEST_DOCUMENTS"
          ? "NEEDS_MORE_DOCUMENTS"
          : proposal.outcome === "SEND_TO_ENHANCED_REVIEW"
            ? "ENHANCED_REVIEW"
            : "WAITING_CHECKER"
      const updated: OrgReview = {
        ...reviewsState[idx]!,
        stage: nextStage,
        makerOperatorId: "operator-current",
        proposal,
      }
      reviewsState[idx] = updated
      return HttpResponse.json(updated)
    }
  ),

  // TODO(api): user-service-organizations (approveOrganizationReview)
  http.post(
    "*/api/v1/admin/organizations/reviews/:reviewId/approval",
    async ({ params, request }) => {
      const body = (await request.json()) as {
        approve?: boolean
        note?: string | null
        overrideReason?: string | null
      }
      if (typeof body.approve !== "boolean") {
        return HttpResponse.json({ code: "VALIDATION_ERROR" }, { status: 400 })
      }
      const idx = reviewsState.findIndex((r) => r.reviewId === params.reviewId)
      if (idx === -1) {
        return HttpResponse.json({ code: "REVIEW_NOT_FOUND" }, { status: 404 })
      }
      const current = reviewsState[idx]!
      const nextStage = !body.approve
        ? "WAITING_MAKER"
        : current.proposal?.outcome === "REJECT"
          ? "REJECTED"
          : "APPROVED"
      const updated: OrgReview = {
        ...current,
        stage: nextStage,
        checkerOperatorId: "operator-checker",
        decidedAt:
          nextStage === "APPROVED" || nextStage === "REJECTED"
            ? new Date().toISOString()
            : null,
      }
      reviewsState[idx] = updated
      return HttpResponse.json(updated)
    }
  ),

  // TODO(api): user-service-organizations (downloadOrganizationReviewDocument)
  http.get(
    "*/api/v1/admin/organizations/reviews/:reviewId/documents/:documentId",
    () => {
      const blob = new Blob(["Giấy tờ tổ chức mẫu (MSW planned)"], {
        type: "application/pdf",
      })
      return new HttpResponse(blob, {
        status: 200,
        headers: { "Content-Type": "application/pdf" },
      })
    }
  ),

  // TODO(api): user-service-organizations (recheckReviewTaxCode)
  http.post(
    "*/api/v1/admin/organizations/reviews/:reviewId/tax-lookup",
    ({ params }) => {
      const idx = reviewsState.findIndex((r) => r.reviewId === params.reviewId)
      if (idx === -1) {
        return HttpResponse.json({ code: "REVIEW_NOT_FOUND" }, { status: 404 })
      }
      const current = reviewsState[idx]!
      const now = new Date()
      const updatedTax: TaxLookupResult = {
        taxCode: current.taxCode,
        legalName:
          current.taxVerification?.legalName ??
          (current.taxCode === "0316892451"
            ? "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên"
            : `Tổ chức MST ${current.taxCode}`),
        internationalName: current.taxVerification?.internationalName ?? null,
        shortName: current.taxVerification?.shortName ?? null,
        address:
          current.taxVerification?.address ?? "Buôn Ma Thuột, Tỉnh Đắk Lắk",
        taxStatus: "VALID_ACTIVE",
        method: "CASSO",
        expiresAt: new Date(now.getTime() + 30 * 86_400_000).toISOString(),
        checkedByOperatorId: "operator-current",
        lookupReference: `casso-recheck-${current.taxCode}-${now.getTime()}`,
        registryStatusText: "NNT đang hoạt động",
        checkedAt: now.toISOString(),
        source: "Cổng thông tin Cục Thuế",
        sourceUpdatedAt: null,
      }
      reviewsState[idx] = { ...current, taxVerification: updatedTax }
      return HttpResponse.json(updatedTax)
    }
  ),

  // TODO(api): user-service-organizations (recordManualTaxLookup)
  http.post(
    "*/api/v1/admin/organizations/reviews/:reviewId/tax-lookup/manual",
    async ({ params, request }) => {
      const idx = reviewsState.findIndex((r) => r.reviewId === params.reviewId)
      if (idx === -1) {
        return HttpResponse.json({ code: "REVIEW_NOT_FOUND" }, { status: 404 })
      }
      const body = (await request.json()) as ManualTaxLookupInput
      const current = reviewsState[idx]!
      const checkedMs = Date.parse(body.checkedAt) || Date.now()
      const updatedTax: TaxLookupResult = {
        taxCode: current.taxCode,
        legalName: body.legalName,
        internationalName: null,
        shortName: null,
        address: body.address ?? current.taxVerification?.address ?? null,
        taxStatus: body.taxStatus,
        method: "OPERATOR_MANUAL",
        expiresAt: new Date(checkedMs + 30 * 86_400_000).toISOString(),
        checkedByOperatorId: "operator-current",
        lookupReference: body.lookupReference,
        registryStatusText: body.registryStatusText ?? null,
        checkedAt: new Date(checkedMs).toISOString(),
        source: body.source,
        sourceUpdatedAt: null,
      }
      reviewsState[idx] = { ...current, taxVerification: updatedTax }
      return HttpResponse.json(updatedTax)
    }
  ),

  // TODO(api): user-service-organizations (recheckOrganizationTaxCode)
  http.post(
    "*/api/v1/admin/organizations/:organizationId/tax-lookup",
    ({ params }) => {
      const now = new Date()
      const updatedTax: TaxLookupResult = {
        taxCode: orgState.taxCode,
        legalName: orgState.legalName,
        internationalName: orgState.taxVerification?.internationalName ?? null,
        shortName: orgState.taxVerification?.shortName ?? null,
        address: orgState.taxVerification?.address ?? "Buôn Ma Thuột, Tỉnh Đắk Lắk",
        taxStatus: "VALID_ACTIVE",
        method: "CASSO",
        expiresAt: new Date(now.getTime() + 30 * 86_400_000).toISOString(),
        checkedByOperatorId: "operator-current",
        lookupReference: `casso-org-${String(params.organizationId)}`,
        registryStatusText: "NNT đang hoạt động",
        checkedAt: now.toISOString(),
        source: "Cổng thông tin Cục Thuế",
        sourceUpdatedAt: null,
      }
      orgState = { ...orgState, taxVerification: updatedTax }
      return HttpResponse.json(updatedTax)
    }
  ),
]
