import type { AppRole } from "@/shared/auth/auth-store"
import { BUYER_ID, CONTRACT_ID } from "./bf04-fixtures"

interface MockOrg {
  organisationId: string
  name: string
  active: boolean
  requestEmail: string
  certificateNumber: string
  lookupSource: "BOA_VIAS" | "IAF_CERTSEARCH" | "ILAC"
  note: string | null
  addedAt: string
}

interface MockCommission {
  commissionId: string
  contractId: string
  milestoneId: string
  org: string
  status: "REQUESTED" | "CASE_ID_CONFIRMED" | "REPORT_UNDER_REVIEW" | "CONFIRMED"
  requestedAt: string
  reportDueAt: string
  caseId: string | null
  confirmedAt: string | null
}

interface MockEmailNotice {
  emailNoticeId: string
  senderDomain: string
  spfDkimResult: "PASS" | "FAIL" | "NONE"
  subject: string
  snippet: string
  receivedAt: string
  suggestedCommissionId: string | null
  suggestedCaseId: string | null
  handled: boolean
}

interface MockPendingReport {
  reportId: string
  fileId: string
  reportFileHash: string
  receivedAt: string
  senderDomain: string
  spfDkimResult: "PASS" | "FAIL" | "NONE"
  subject: string
  commissionId: string | null
  contractId: string | null
  milestoneId: string | null
}

const orgs: MockOrg[] = [
  {
    organisationId: "22000000-0000-4000-8000-000000000001",
    name: "SGS Vietnam",
    active: true,
    requestEmail: "agri-intake@sgs-mock.example",
    certificateNumber: "VILAS-0142",
    lookupSource: "BOA_VIAS",
    note: "Tổ chức giám định hàng nông sản được công nhận VILAS.",
    addedAt: "2026-11-01T03:00:00Z",
  },
  {
    organisationId: "22000000-0000-4000-8000-000000000002",
    name: "Bureau Veritas Vietnam",
    active: true,
    requestEmail: "commodities@bv-mock.example",
    certificateNumber: "IAF-8891",
    lookupSource: "IAF_CERTSEARCH",
    note: null,
    addedAt: "2026-11-05T03:00:00Z",
  },
  {
    organisationId: "22000000-0000-4000-8000-000000000003",
    name: "Control Union Legacy",
    active: false,
    requestEmail: "legacy@cu-mock.example",
    certificateNumber: "ILAC-0041",
    lookupSource: "ILAC",
    note: "Ngừng nhận hợp đồng mới từ 20/11.",
    addedAt: "2026-10-15T03:00:00Z",
  },
]

const commissions: MockCommission[] = [
  {
    commissionId: "33000000-0000-4000-8000-000000000001",
    contractId: CONTRACT_ID,
    milestoneId: "6d000000-0000-4000-8000-000000000006",
    org: "SGS Vietnam",
    status: "REQUESTED",
    requestedAt: "2026-11-29T08:30:00Z",
    reportDueAt: "2026-12-12T10:00:00Z",
    caseId: null,
    confirmedAt: null,
  },
  {
    commissionId: "33000000-0000-4000-8000-000000000002",
    contractId: CONTRACT_ID,
    milestoneId: "6d000000-0000-4000-8000-000000000007",
    org: "Bureau Veritas Vietnam",
    status: "CASE_ID_CONFIRMED",
    requestedAt: "2026-11-25T04:00:00Z",
    reportDueAt: "2026-12-09T10:00:00Z",
    caseId: "BV-VN-2026-771",
    confirmedAt: null,
  },
]

const emailNotices: MockEmailNotice[] = [
  {
    emailNoticeId: "44000000-0000-4000-8000-000000000001",
    senderDomain: "sgs-mock.example",
    spfDkimResult: "PASS",
    subject: "Acknowledgement of inspection request - Case SGS-2026-091",
    snippet: "We received your coffee lot inspection request. Reference case SGS-2026-091.",
    receivedAt: "2026-11-29T09:15:00Z",
    suggestedCommissionId: "33000000-0000-4000-8000-000000000001",
    suggestedCaseId: "SGS-2026-091",
    handled: false,
  },
]

const pendingReports: MockPendingReport[] = [
  {
    reportId: "55000000-0000-4000-8000-000000000001",
    fileId: "66000000-0000-4000-8000-000000000001",
    reportFileHash: "a".repeat(64),
    receivedAt: "2026-11-29T11:00:00Z",
    senderDomain: "bv-mock.example",
    spfDkimResult: "PASS",
    subject: "Final Inspection Certificate - BV-VN-2026-771",
    commissionId: "33000000-0000-4000-8000-000000000002",
    contractId: CONTRACT_ID,
    milestoneId: "6d000000-0000-4000-8000-000000000007",
  },
  {
    reportId: "55000000-0000-4000-8000-000000000002",
    fileId: "66000000-0000-4000-8000-000000000002",
    reportFileHash: "b".repeat(64),
    receivedAt: "2026-11-29T12:15:00Z",
    senderDomain: "sgs-mock.example",
    spfDkimResult: "NONE",
    subject: "Coffee quality analysis report (unmatched ref)",
    commissionId: null,
    contractId: null,
    milestoneId: null,
  },
]

const manualUploadedFiles = new Set<string>()

function err(status: number, code: string, path: string) {
  return {
    status,
    data: {
      timestamp: new Date().toISOString(),
      status,
      error: code,
      code,
      message: code,
      path,
      traceId: "mock-trace",
    },
  }
}

export function registerLevel2CommissionMock(
  contractId: string,
  milestoneId: string,
  org: string
) {
  const existing = commissions.find(
    (c) => c.contractId === contractId && c.milestoneId === milestoneId
  )
  if (existing) return existing
  const created: MockCommission = {
    commissionId: crypto.randomUUID(),
    contractId,
    milestoneId,
    org,
    status: "REQUESTED",
    requestedAt: new Date().toISOString(),
    reportDueAt: new Date(Date.now() + 14 * 86400_000).toISOString(),
    caseId: null,
    confirmedAt: null,
  }
  commissions.unshift(created)
  return created
}

export function handleLevel2Mock(
  method: string,
  path: string,
  params: Record<string, unknown>,
  body: unknown,
  viewer: AppRole
): { status: number; data?: unknown } | null {
  if (path === "/api/v1/inspections/level2-organisations") {
    if (method === "get") {
      const sorted = [...orgs].sort((a, b) => a.name.localeCompare(b.name))
      if (viewer === "ADMIN") return { status: 200, data: sorted }
      return {
        status: 200,
        data: sorted
          .filter((o) => o.active)
          .map((o) => ({
            ...o,
            requestEmail: null,
            certificateNumber: null,
            lookupSource: null,
            note: null,
          })),
      }
    }
    if (method === "post") {
      if (viewer !== "ADMIN") return err(403, "FORBIDDEN", path)
      const payload = (body ?? {}) as Partial<MockOrg>
      const name = (payload.name ?? "").trim()
      if (!name || !payload.requestEmail || !payload.certificateNumber || !payload.lookupSource) {
        return err(400, "VALIDATION_ERROR", path)
      }
      if (orgs.some((o) => o.name.trim().toLowerCase() === name.toLowerCase())) {
        return err(409, "LEVEL2_ORG_EXISTS", path)
      }
      const created: MockOrg = {
        organisationId: crypto.randomUUID(),
        name,
        active: true,
        requestEmail: payload.requestEmail,
        certificateNumber: payload.certificateNumber,
        lookupSource: payload.lookupSource,
        note: payload.note ?? null,
        addedAt: new Date().toISOString(),
      }
      orgs.push(created)
      return { status: 201, data: created }
    }
  }

  const orgPatch = path.match(/^\/api\/v1\/inspections\/level2-organisations\/([^/]+)$/)
  if (method === "patch" && orgPatch) {
    if (viewer !== "ADMIN") return err(403, "FORBIDDEN", path)
    const org = orgs.find((o) => o.organisationId === orgPatch[1])
    if (!org) return err(404, "LEVEL2_ORG_NOT_FOUND", path)
    const payload = (body ?? {}) as Partial<MockOrg>
    if (payload.requestEmail !== undefined) org.requestEmail = payload.requestEmail
    if (payload.certificateNumber !== undefined) org.certificateNumber = payload.certificateNumber
    if (payload.lookupSource !== undefined) org.lookupSource = payload.lookupSource
    if (payload.note !== undefined) org.note = payload.note
    if (payload.active !== undefined) org.active = payload.active
    return { status: 200, data: org }
  }

  const statusMatch = path.match(/^\/api\/v1\/inspections\/([^/]+)\/milestones\/([^/]+)\/level2$/)
  if (method === "get" && statusMatch) {
    if (!["BUYER", "SELLER", "ARBITRATOR", "OPERATOR"].includes(viewer)) {
      return err(403, "FORBIDDEN", path)
    }
    const found = commissions.find(
      (c) => c.contractId === statusMatch[1] && c.milestoneId === statusMatch[2]
    )
    if (!found) return err(404, "LEVEL2_COMMISSION_NOT_FOUND", path)
    return {
      status: 200,
      data: {
        commissionId: found.commissionId,
        org: found.org,
        status: found.status,
        requestedAt: found.requestedAt,
        reportDueAt: found.reportDueAt,
        caseId: found.caseId,
        confirmedAt: found.confirmedAt,
      },
    }
  }

  if (!path.startsWith("/api/v1/admin/inspections/level2/")) return null
  if (viewer !== "OPERATOR") return err(403, "FORBIDDEN", path)

  if (method === "get" && path === "/api/v1/admin/inspections/level2/commissions") {
    const statusFilter = params.status as string | undefined
    const items = statusFilter
      ? commissions.filter((c) => c.status === statusFilter)
      : commissions
    return { status: 200, data: items }
  }

  const caseIdMatch = path.match(/^\/api\/v1\/admin\/inspections\/level2\/commissions\/([^/]+)\/case-id$/)
  if (method === "post" && caseIdMatch) {
    const commission = commissions.find((c) => c.commissionId === caseIdMatch[1])
    if (!commission) return err(404, "LEVEL2_COMMISSION_NOT_FOUND", path)
    if (commission.status !== "REQUESTED") return err(409, "COMMISSION_STATE_CONFLICT", path)
    const payload = (body ?? {}) as { caseId?: string; emailNoticeId?: string }
    if (!payload.caseId?.trim()) return err(400, "VALIDATION_ERROR", path)
    commission.caseId = payload.caseId.trim()
    commission.status = "CASE_ID_CONFIRMED"
    if (payload.emailNoticeId) {
      const notice = emailNotices.find((n) => n.emailNoticeId === payload.emailNoticeId)
      if (!notice) return err(404, "EMAIL_NOTICE_NOT_FOUND", path)
      notice.handled = true
    }
    return { status: 200, data: commission }
  }

  if (method === "get" && path === "/api/v1/admin/inspections/level2/email-notices") {
    const handled = params.handled === true || params.handled === "true"
    return {
      status: 200,
      data: emailNotices.filter((n) => n.handled === handled),
    }
  }

  if (method === "get" && path === "/api/v1/admin/inspections/level2/reports") {
    return { status: 200, data: pendingReports }
  }

  const reviewMatch = path.match(/^\/api\/v1\/admin\/inspections\/level2\/reports\/([^/]+)\/review$/)
  if (method === "post" && reviewMatch) {
    const idx = pendingReports.findIndex((r) => r.reportId === reviewMatch[1])
    if (idx === -1) return err(404, "REPORT_NOT_FOUND", path)
    const report = pendingReports[idx]!
    const payload = (body ?? {}) as { decision?: string; commissionId?: string; normalizedResult?: unknown }
    if (!payload.commissionId) return err(400, "VALIDATION_ERROR", path)
    if (report.commissionId && report.commissionId !== payload.commissionId) {
      return err(409, "COMMISSION_MISMATCH", path)
    }
    const commission = commissions.find((c) => c.commissionId === payload.commissionId)
    if (!commission) return err(404, "LEVEL2_COMMISSION_NOT_FOUND", path)
    if (payload.decision === "APPROVE") {
      if (!payload.normalizedResult) return err(400, "VALIDATION_ERROR", path)
      commission.status = "CONFIRMED"
      commission.confirmedAt = new Date().toISOString()
    }
    pendingReports.splice(idx, 1)
    return { status: 204 }
  }

  const manualFileMatch = path.match(/^\/api\/v1\/admin\/inspections\/level2\/commissions\/([^/]+)\/manual-report-files$/)
  if (method === "post" && manualFileMatch) {
    const commission = commissions.find((c) => c.commissionId === manualFileMatch[1])
    if (!commission) return err(404, "LEVEL2_COMMISSION_NOT_FOUND", path)
    if (commission.status !== "REQUESTED" && commission.status !== "CASE_ID_CONFIRMED") {
      return err(409, "COMMISSION_STATE_CONFLICT", path)
    }
    const fileId = `9a000000-0000-4000-8000-${String(manualUploadedFiles.size + 1).padStart(12, "0")}`
    manualUploadedFiles.add(fileId)
    return { status: 202, data: { fileId, status: "READY" } }
  }

  const manualReportMatch = path.match(/^\/api\/v1\/admin\/inspections\/level2\/commissions\/([^/]+)\/manual-reports$/)
  if (method === "post" && manualReportMatch) {
    const commission = commissions.find((c) => c.commissionId === manualReportMatch[1])
    if (!commission) return err(404, "LEVEL2_COMMISSION_NOT_FOUND", path)
    const payload = (body ?? {}) as { fileId?: string; normalizedResult?: unknown }
    if (!payload.fileId || !manualUploadedFiles.has(payload.fileId)) {
      return err(400, "REPORT_FILE_NOT_UPLOADED", path)
    }
    if (!payload.normalizedResult) return err(400, "VALIDATION_ERROR", path)
    commission.status = "CONFIRMED"
    commission.confirmedAt = new Date().toISOString()
    return { status: 201 }
  }

  void BUYER_ID
  return null
}
