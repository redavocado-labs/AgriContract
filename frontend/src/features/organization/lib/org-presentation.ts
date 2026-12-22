import { parseApiError } from "@/shared/api/errors"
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

const ORGANIZATION_ERROR_MESSAGES: Record<string, string> = {
  REVIEW_NOT_FOUND: "Không tìm thấy hồ sơ duyệt tổ chức này.",
  SAME_OPERATOR:
    "Bạn là vận hành viên đã đề xuất bước 1 nên không thể tự phê duyệt bước 2.",
  OVERRIDE_REASON_REQUIRED:
    "Cần nhập lý do duyệt dù dữ liệu nguồn không khớp trước khi phê duyệt.",
  TAX_LOOKUP_UNAVAILABLE:
    "Cổng tra cứu mã số thuế đang tạm gián đoạn. Vui lòng thử lại sau.",
  TAX_CODE_INVALID: "Mã số thuế không hợp lệ. Vui lòng kiểm tra lại.",
  ORGANIZATION_NOT_FOUND: "Không tìm thấy thông tin tổ chức.",
  ORGANIZATION_NOT_VERIFIED: "Tổ chức chưa được xác minh.",
  ORGANIZATION_LOCKED: "Tổ chức hiện đang bị khoá giao dịch.",
  MEMBER_NOT_FOUND: "Không tìm thấy thành viên trong tổ chức.",
  MEMBER_SUSPENDED: "Thành viên đang bị tạm đình chỉ.",
  NOT_ORGANIZATION_MEMBER: "Bạn không thuộc tổ chức này.",
  INVITATION_NOT_FOUND: "Không tìm thấy lời mời thành viên.",
  INVITATION_EXPIRED: "Lời mời đã hết hạn.",
  AUTHORIZATION_NOT_FOUND: "Không tìm thấy uỷ quyền đang hiệu lực của thành viên.",
  AUTHORIZATION_EXPIRED: "Uỷ quyền của thành viên đã hết hạn.",
  PERMISSION_MISSING: "Bạn không có đủ quyền trong tổ chức để thực hiện thao tác này.",
  ROLE_FORBIDDEN: "Tài khoản của bạn không có quyền thực hiện thao tác này.",
  FILE_TOO_LARGE: "Tệp vượt quá dung lượng cho phép.",
  FILE_NOT_READY: "Tệp đang được kiểm tra an toàn. Vui lòng thử lại sau vài giây.",
  FILE_REJECTED: "Tệp không đạt kiểm tra an toàn. Vui lòng tải tệp khác.",
  VALIDATION_ERROR: "Thông tin nhập chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_FAILED: "Thông tin nhập chưa hợp lệ. Vui lòng kiểm tra lại.",
  UNAUTHORIZED: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  FORBIDDEN: "Bạn không có quyền thực hiện thao tác quản trị tổ chức này.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu vừa xung đột với thao tác trước. Vui lòng tải lại trang.",
}

/** Rule C-06: map backend organization error codes to Vietnamese copy. */
export function organizationError(error: unknown): string {
  const { status, code } = parseApiError(error)
  if (code && ORGANIZATION_ERROR_MESSAGES[code]) {
    return ORGANIZATION_ERROR_MESSAGES[code]
  }
  if (status === 401) return ORGANIZATION_ERROR_MESSAGES.UNAUTHORIZED!
  if (status === 403) return ORGANIZATION_ERROR_MESSAGES.FORBIDDEN!
  if (status === 404) return "Không tìm thấy hồ sơ hoặc thành viên được yêu cầu."
  if (status === 409) {
    return "Trạng thái hồ sơ tổ chức vừa thay đổi. Vui lòng tải lại trước khi thử lại."
  }
  if (status === 400 || status === 422) {
    return ORGANIZATION_ERROR_MESSAGES.VALIDATION_ERROR!
  }
  if (status >= 500) {
    return "Dịch vụ quản lý tổ chức đang gặp sự cố. Vui lòng thử lại sau."
  }
  return "Không thể xử lý thao tác tổ chức lúc này. Vui lòng kiểm tra kết nối và thử lại."
}
