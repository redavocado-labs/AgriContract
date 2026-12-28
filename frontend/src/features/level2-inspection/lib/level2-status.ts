import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { LookupSource } from "../api/allowlist"
import type {
  ExternalVerificationStatus,
  Level2Commission,
  Level2CommissionStatus,
  Level2InspectionStatus,
  SpfDkimResult,
} from "../api/level2-intake"

export const LOOKUP_SOURCES: ReadonlyArray<{
  value: LookupSource
  label: string
  url: string
}> = [
  {
    value: "BOA_VIAS",
    label: "BoA-VIAS",
    url: "https://www.boa.gov.vn",
  },
  {
    value: "IAF_CERTSEARCH",
    label: "IAF CertSearch",
    url: "https://www.iafcertsearch.org",
  },
  {
    value: "ILAC",
    label: "ILAC",
    url: "https://ilac.org/signatory-search",
  },
]

export function lookupSourceMeta(source: LookupSource) {
  return (
    LOOKUP_SOURCES.find((item) => item.value === source) ?? LOOKUP_SOURCES[0]!
  )
}

export const SPF_DKIM_BADGE: Record<
  SpfDkimResult,
  { label: string; variant: "success" | "danger" | "neutral" }
> = {
  PASS: { label: "Email đã xác thực", variant: "success" },
  FAIL: { label: "Email không khớp tên miền", variant: "danger" },
  NONE: { label: "Email chưa xác thực", variant: "neutral" },
}

export const EXTERNAL_VERIFICATION_OPTIONS: ReadonlyArray<{
  value: "" | ExternalVerificationStatus
  label: string
}> = [
  { value: "", label: "Không chọn" },
  { value: "VERIFIED", label: "Đã xác minh trên cổng tổ chức" },
  { value: "NOT_VERIFIED", label: "Chưa xác minh được" },
  { value: "NOT_AVAILABLE", label: "Tổ chức không có cổng tra cứu" },
]

export const LEVEL2_COMMISSION_STATUS_LABEL: Record<
  Level2CommissionStatus,
  string
> = {
  REQUESTED: "Đã gửi yêu cầu",
  CASE_ID_CONFIRMED: "Đã xác nhận mã hồ sơ",
  REPORT_UNDER_REVIEW: "Báo cáo chờ duyệt",
  CONFIRMED: "Đã xác nhận kết quả",
}

export const LEVEL2_COMMISSION_STATUS_VARIANT: Record<
  Level2CommissionStatus,
  "info" | "warning" | "success"
> = {
  REQUESTED: "info",
  CASE_ID_CONFIRMED: "info",
  REPORT_UNDER_REVIEW: "warning",
  CONFIRMED: "success",
}

export function formatLevel2StatusHeadline(
  info: Level2InspectionStatus
): string {
  switch (info.status) {
    case "REQUESTED":
      return `Đã gửi yêu cầu tới ${info.org} lúc ${vietnamTime(info.requestedAt)}`
    case "CASE_ID_CONFIRMED":
      return `${info.org} đã nhận hồ sơ (mã ${info.caseId ?? "—"})`
    case "REPORT_UNDER_REVIEW":
      return "Đã nhận báo cáo, đang được xác nhận"
    case "CONFIRMED":
      return `Đã xác nhận kết quả giám định cấp 2 – ${info.org}`
  }
}

export function level2PartyNote(org: string): string {
  return `Báo cáo được ${org} gửi đồng thời tới bạn, bên kia và hòm thư của AgriContract.`
}

export function formatEmailNoticeSuggestion(
  suggestedCaseId: string | null,
  suggestedCommissionId: string | null
): string | null {
  if (!suggestedCaseId || !suggestedCommissionId) return null
  return `Gợi ý: mã hồ sơ ${suggestedCaseId} có thể thuộc yêu cầu ${suggestedCommissionId.slice(0, 8)}`
}

/**
 * Ack confirmation targets REQUESTED commissions; when the system suggests one,
 * narrow selectable alternatives to REQUESTED commissions of that same org.
 */
export function selectableAckCommissions(
  commissions: readonly Level2Commission[],
  suggestedCommissionId: string | null
): Level2Commission[] {
  const requested = commissions.filter((item) => item.status === "REQUESTED")
  if (!suggestedCommissionId) return requested
  const suggested = requested.find(
    (item) => item.commissionId === suggestedCommissionId
  )
  if (!suggested) return requested
  return requested.filter((item) => item.org === suggested.org)
}

export function selectableManualCommissions(
  commissions: readonly Level2Commission[]
): Level2Commission[] {
  return commissions.filter(
    (item) =>
      item.status === "CASE_ID_CONFIRMED" || item.status === "REQUESTED"
  )
}
