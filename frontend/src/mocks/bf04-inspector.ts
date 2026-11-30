import type { AppRole } from "@/shared/auth/auth-store"

const uploadedReportFiles = new Map<string, "PROCESSING" | "READY">()

export function handleInspectorMock(
  method: string,
  path: string,
  body: unknown,
  viewer: AppRole
): { status: number; data?: unknown } | null {
  if (method === "get" && path === "/api/v1/inspector/assignments") {
    if (viewer !== "INSPECTOR") return { status: 403, data: { status: 403, code: "FORBIDDEN" } }
    const day = 24 * 60 * 60 * 1000
    return {
      status: 200,
      data: [
        {
          commissionId: "c1500000-0000-4000-8000-000000000001",
          contractId: "44444444-4444-4444-8444-444444444444",
          milestoneId: "10000000-0000-4000-8000-000000000001",
          assignedAt: new Date(Date.now() - day).toISOString(),
          reportDueAt: new Date(Date.now() + 2 * day).toISOString(),
          endedAt: null,
          status: "PENDING",
        },
        {
          commissionId: "c1500000-0000-4000-8000-000000000002",
          contractId: "44444444-4444-4444-8444-444444444444",
          milestoneId: "10000000-0000-4000-8000-000000000002",
          assignedAt: new Date(Date.now() - 10 * day).toISOString(),
          reportDueAt: new Date(Date.now() - 7 * day).toISOString(),
          endedAt: new Date(Date.now() - 8 * day).toISOString(),
          status: "SUBMITTED",
        },
      ],
    }
  }
  if (!path.startsWith("/api/v1/inspections/")) return null

  if (viewer !== "INSPECTOR") {
    return {
      status: 403,
      data: {
        timestamp: new Date().toISOString(),
        status: 403,
        error: "Forbidden",
        code: "FORBIDDEN",
        message: "No authorized inspection assignment",
        path,
        traceId: "mock-trace",
      },
    }
  }

  const uploadMatch = path.match(
    /^\/api\/v1\/inspections\/([^/]+)\/milestones\/([^/]+)\/report-files$/
  )
  if (method === "post" && uploadMatch) {
    const fileId = `9f000000-0000-4000-8000-${String(uploadedReportFiles.size + 1).padStart(12, "0")}`
    uploadedReportFiles.set(fileId, "READY")
    return { status: 202, data: { fileId, status: "READY" } }
  }

  const submitMatch = path.match(
    /^\/api\/v1\/inspections\/([^/]+)\/milestones\/([^/]+)\/reports$/
  )
  if (method === "post" && submitMatch) {
    const payload = (body ?? {}) as {
      reportFileId?: string
      normalizedResult?: {
        measurementStatus?: string
        inconclusiveReasons?: string[]
      }
    }
    if (!payload.reportFileId || !uploadedReportFiles.has(payload.reportFileId)) {
      return {
        status: 400,
        data: {
          timestamp: new Date().toISOString(),
          status: 400,
          error: "Bad Request",
          code: "REPORT_FILE_NOT_UPLOADED",
          message: "REPORT_FILE_NOT_UPLOADED",
          path,
          traceId: "mock-trace",
        },
      }
    }
    return { status: 201 }
  }

  return null
}
