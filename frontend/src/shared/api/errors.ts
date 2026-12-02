import axios from "axios"

/**
 * ErrorEnvelope of golden-flow-api.yaml: every service answers errors as
 * {timestamp, status, error, code, message, path, traceId}. Success bodies are
 * the raw DTO, with no wrapper (D32).
 */
export interface ErrorEnvelope {
  timestamp: string
  status: number
  error: string
  code: string
  message: string
  path: string
  traceId: string
}

export interface ApiError {
  status: number
  code: string
  message: string
  traceId?: string
}

export interface ServerFieldError {
  field: string
  rawMessage: string
}

const CODE = /^[A-Z][A-Z0-9_]*$/
const FIELD_PAIR = /^([a-zA-Z0-9_.[\]]+):\s*(.+)$/

export function isErrorEnvelope(value: unknown): value is ErrorEnvelope {
  return (
    typeof value === "object" &&
    value !== null &&
    "code" in value &&
    typeof value.code === "string" &&
    CODE.test(value.code) &&
    "status" in value &&
    typeof value.status === "number"
  )
}

export function parseApiError(error: unknown): ApiError {
  const response = axios.isAxiosError(error) ? error.response : undefined
  const body: unknown = response?.data
  const status = response?.status ?? 0
  if (isErrorEnvelope(body)) {
    return {
      status,
      code: body.code,
      message: typeof body.message === "string" ? body.message : "",
      traceId: typeof body.traceId === "string" ? body.traceId : undefined,
    }
  }
  // Gateway HTML, proxy errors and network failures carry no envelope.
  return {
    status,
    code: status ? `HTTP_${status}` : "NETWORK_ERROR",
    message: status
      ? "Yêu cầu không thành công. Vui lòng thử lại."
      : "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.",
  }
}

/**
 * Extract field-level validation failures from either a structured `fieldErrors`
 * array or Java `ErrorEnvelopeExceptionHandler` ("field: reason, other: reason").
 */
export function extractServerFieldErrors(error: unknown): ServerFieldError[] {
  const response = axios.isAxiosError(error) ? error.response : undefined
  const body: unknown = response?.data
  if (!body || typeof body !== "object") return []

  if ("fieldErrors" in body && Array.isArray(body.fieldErrors)) {
    const out: ServerFieldError[] = []
    for (const item of body.fieldErrors) {
      if (
        item &&
        typeof item === "object" &&
        "field" in item &&
        typeof item.field === "string"
      ) {
        const raw =
          "message" in item && typeof item.message === "string"
            ? item.message
            : ""
        out.push({ field: item.field, rawMessage: raw })
      }
    }
    if (out.length > 0) return out
  }

  if (
    isErrorEnvelope(body) &&
    body.code === "VALIDATION_FAILED" &&
    typeof body.message === "string"
  ) {
    const out: ServerFieldError[] = []
    for (const part of body.message.split(/,\s+(?=[a-zA-Z0-9_.[\]]+:)/)) {
      const match = FIELD_PAIR.exec(part.trim())
      if (match?.[1] && match[2]) {
        out.push({ field: match[1], rawMessage: match[2].trim() })
      }
    }
    return out
  }

  return []
}

/**
 * Bind server 400 validation errors to matching react-hook-form inputs using
 * localized Vietnamese messages (C-06: never leak raw Spring English strings).
 * Returns true if at least one field error was applied.
 */
export function applyServerFieldErrors<TField extends string>(
  error: unknown,
  setError: (field: TField, err: { type: string; message: string }) => void,
  allowedFields: readonly TField[],
  fieldMessages: Partial<Record<TField, string>> = {}
): boolean {
  const allowed = new Set<string>(allowedFields)
  const extracted = extractServerFieldErrors(error)
  let applied = false
  for (const item of extracted) {
    const segments = item.field.split(".")
    const baseField = segments[0] ?? item.field
    const leafField = segments[segments.length - 1] ?? item.field
    const target = allowed.has(item.field)
      ? (item.field as TField)
      : allowed.has(leafField)
        ? (leafField as TField)
        : allowed.has(baseField)
          ? (baseField as TField)
          : null
    if (!target) continue
    setError(target, {
      type: "server",
      message:
        fieldMessages[target] ?? "Giá trị chưa hợp lệ. Vui lòng kiểm tra lại.",
    })
    applied = true
  }
  return applied
}
