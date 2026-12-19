import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { KycDocument, KycDocumentType } from "../api/kyc-documents"

export const KYC_DOCUMENT_TYPE_LABELS: Record<KycDocumentType, string> = {
  BUSINESS_LICENSE: "Giấy phép kinh doanh",
  AUTHORIZATION_LETTER: "Giấy uỷ quyền",
  OTHER: "Giấy tờ khác",
}

export const KYC_DOCUMENT_TYPE_OPTIONS: Array<{
  value: KycDocumentType
  label: string
}> = [
  {
    value: "BUSINESS_LICENSE",
    label: KYC_DOCUMENT_TYPE_LABELS.BUSINESS_LICENSE,
  },
  {
    value: "AUTHORIZATION_LETTER",
    label: KYC_DOCUMENT_TYPE_LABELS.AUTHORIZATION_LETTER,
  },
  { value: "OTHER", label: KYC_DOCUMENT_TYPE_LABELS.OTHER },
]

export const kycDocumentStatusMeta: Record<
  KycDocument["status"],
  { variant: "neutral" | "success" | "danger"; label: string }
> = {
  PROCESSING: { variant: "neutral", label: "Đang kiểm tra" },
  READY: { variant: "success", label: "Sẵn sàng" },
  FAILED: { variant: "danger", label: "Bị từ chối" },
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) {
    return `${Math.round(bytes / 1024)} KB`
  }
  const mb = bytes / (1024 * 1024)
  return `${new Intl.NumberFormat("vi-VN", {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(mb)} MB`
}

export function formatDocumentUploadedAt(iso: string): string {
  return vietnamTime(iso)
}
