import type {
  OrgPermission,
  OrgReview,
  OrgStatus,
  OrgType,
  TaxLookupResult,
} from "../api/organizations"

export const ORG_PERMISSION_LABEL: Record<OrgPermission, string> = {
  ADMINISTER: "Quản trị",
  TRADE: "Giao dịch",
  SIGN: "Ký hợp đồng",
}

export const ORG_TYPE_LABEL: Record<OrgType, string> = {
  ENTERPRISE: "Doanh nghiệp / HTX",
  HOUSEHOLD: "Hộ kinh doanh / Cá nhân",
}

export function orgStatusMeta(status: OrgStatus): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "VERIFIED":
      return { label: "Đã xác minh", variant: "success" }
    case "PENDING_REVIEW":
      return { label: "Chờ 2 vận hành viên duyệt", variant: "warning" }
    case "REJECTED":
      return { label: "Bị từ chối", variant: "danger" }
    case "SUSPENDED":
      return { label: "Tạm đình chỉ", variant: "danger" }
  }
}

export function taxStatusMeta(status: TaxLookupResult["taxStatus"]): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "VALID_ACTIVE":
      return { label: "Đang hoạt động", variant: "success" }
    case "INACTIVE":
      return { label: "Ngừng hoạt động", variant: "danger" }
    case "INVALID":
      return { label: "Không tồn tại", variant: "danger" }
    case "SOURCE_UNAVAILABLE":
      return { label: "Cổng thuế tạm gián đoạn", variant: "warning" }
    case "EXPIRED_RECHECK_REQUIRED":
      return { label: "Quá hạn 30 ngày — cần tra lại", variant: "warning" }
  }
}

export function taxMethodLabel(
  method: TaxLookupResult["method"] | undefined
): string {
  return method === "OPERATOR_MANUAL"
    ? "Vận hành viên tra tay trên cổng chính thức"
    : "Đối chiếu tự động từ sổ thuế quốc gia"
}

export function reviewKindLabel(kind: OrgReview["kind"]): string {
  switch (kind) {
    case "APPLICATION":
      return "Đăng ký tổ chức mới"
    case "AUTHORIZATION":
      return "Cấp quyền ký / uỷ quyền"
    case "REPRESENTATIVE_CHANGE":
      return "Thay đổi đại diện pháp luật"
    case "REPRESENTATIVE_REQUEST":
      return "Công văn đại diện pháp luật"
  }
}

export function reviewStageMeta(stage: OrgReview["stage"]): {
  label: string
  variant: "info" | "warning" | "success" | "danger" | "neutral"
} {
  switch (stage) {
    case "WAITING_MAKER":
      return { label: "Chờ bước 1 (đề xuất)", variant: "info" }
    case "WAITING_CHECKER":
      return { label: "Chờ bước 2 (phê duyệt)", variant: "warning" }
    case "NEEDS_MORE_DOCUMENTS":
      return { label: "Yêu cầu bổ sung giấy tờ", variant: "warning" }
    case "ENHANCED_REVIEW":
      return { label: "Rà soát tăng cường", variant: "danger" }
    case "APPROVED":
      return { label: "Đã duyệt", variant: "success" }
    case "REJECTED":
      return { label: "Đã từ chối", variant: "danger" }
  }
}

export const ANOMALY_SIGNAL_LABEL: Record<
  OrgReview["anomalySignals"][number],
  string
> = {
  SHARED_TAX_CODE_ACCOUNTS: "Nhiều tài khoản dùng chung MST",
  DUPLICATE_DOCUMENT_HASH: "Trùng tệp giấy tờ đã nộp trước đó",
  REPRESENTATIVE_MISMATCH: "Thông tin đại diện pháp luật lệch ĐKKD",
  SHARED_CONTACT: "Trùng thông tin liên hệ với tài khoản khác",
  FREQUENT_CHANGES: "Thay đổi quyền/đại diện bất thường",
}
