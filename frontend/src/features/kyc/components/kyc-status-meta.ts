import type { VerificationStatus } from "../api/kyc"

export const kycStatusMeta: Record<
  VerificationStatus,
  { label: string; variant: "warning" | "success" | "danger" }
> = {
  PENDING: { label: "Chờ xác minh", variant: "warning" },
  VERIFIED: { label: "Đã xác minh", variant: "success" },
  REJECTED: { label: "Từ chối", variant: "danger" },
}
