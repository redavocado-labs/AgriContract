import type { AppRole } from "@/shared/auth/auth-store"

const uploadedReportFiles = new Map<string, "PROCESSING" | "READY">()

export function handleInspectorMock(
  method: string,
  path: string,
  body: unknown,
  viewer: AppRole
): { status: number; data?: unknown } | null {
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
