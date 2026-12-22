import { parseApiError } from "@/shared/api/errors"
import type {
  EudrStatus,
  EvidenceDocumentRequest,
  EvidencePackage,
  Layer2Question,
  LegalLandUse,
  PlotLegalDocument,
  SatelliteChange,
  SellerResponsibility,
} from "../api/eudr"

export function eudrStatusMeta(status: EudrStatus): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "PASS":
      return { label: "Đạt sàng lọc EUDR", variant: "success" }
    case "NOT_PASS":
      return { label: "Chưa đạt sàng lọc EUDR", variant: "danger" }
    case "INCONCLUSIVE":
      return { label: "Chưa đủ dữ liệu", variant: "warning" }
    case "PENDING":
      return { label: "Đang sàng lọc", variant: "neutral" }
  }
}

export function satelliteChangeMeta(status: SatelliteChange): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "NOT_RUN":
      return { label: "Không cần chạy (Tầng 1 rủi ro thấp)", variant: "neutral" }
    case "PENDING":
      return { label: "Đang đối chiếu vệ tinh", variant: "neutral" }
    case "NONE":
      return { label: "Không phát hiện biến động rừng", variant: "success" }
    case "DETECTED":
      return { label: "Phát hiện biến động sau 31/12/2020", variant: "danger" }
    case "INSUFFICIENT_DATA":
      return { label: "Ảnh vệ tinh chưa đủ độ phủ", variant: "warning" }
  }
}

export function legalLandUseMeta(status: LegalLandUse): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "CONFIRMED":
      return { label: "Đã đối chiếu giấy tờ đất", variant: "success" }
    case "NOT_CONFIRMED":
      return { label: "Giấy tờ đất chưa khớp lô", variant: "danger" }
    case "UNKNOWN":
      return { label: "Chưa đối chiếu giấy tờ", variant: "neutral" }
  }
}

export function sellerResponsibilityMeta(status: SellerResponsibility): {
  label: string
  variant: "success" | "warning" | "danger" | "neutral"
} {
  switch (status) {
    case "NOT_INVOLVED":
      return { label: "Bên bán không gây biến động", variant: "success" }
    case "INVOLVED":
      return { label: "Có dấu hiệu liên quan bên bán", variant: "danger" }
    case "UNKNOWN":
      return { label: "Chưa xác định", variant: "neutral" }
  }
}

export const LAYER2_QUESTION_LABEL: Record<Layer2Question["question"], string> =
  {
    TREE_COVER_2020: "Có độ che phủ cây/rừng tại mốc cuối 2020?",
    COMMODITY_2020: "Đã là vùng trồng cây lâu năm / cà phê từ 2020?",
    DISTURBANCE_BEFORE_2021: "Có biến động tán cây trước mốc 2021?",
    DISTURBANCE_AFTER_2020: "Có biến động tán cây sau mốc 31/12/2020?",
  }

export const LEGAL_DOC_KIND_LABEL: Record<PlotLegalDocument["kind"], string> = {
  LAND_USE_CERTIFICATE: "Sổ đỏ / GCN quyền sử dụng đất",
  LOCAL_AUTHORITY_LETTER: "Văn bản xác nhận của địa phương",
  CADASTRAL_EXTRACT: "Trích lục bản đồ địa chính",
}

export function evidencePackageStatusMeta(
  status: EvidencePackage["status"]
): {
  label: string
  variant: "success" | "warning" | "danger" | "info"
} {
  switch (status) {
    case "FINAL":
      return { label: "Sẵn sàng tải xuống", variant: "success" }
    case "FROZEN":
      return { label: "Đang đóng gói tệp", variant: "info" }
    case "GENERATION_FAILED":
      return { label: "Lỗi tạo tệp — cần chạy lại", variant: "danger" }
  }
}

export function docRequestStatusMeta(
  status: EvidenceDocumentRequest["status"]
): {
  label: string
  variant: "success" | "warning" | "danger"
} {
  switch (status) {
    case "PENDING":
      return { label: "Chờ bên bán quyết định", variant: "warning" }
    case "APPROVED":
      return { label: "Bên bán đã chấp thuận", variant: "success" }
    case "REFUSED":
      return { label: "Bên bán từ chối", variant: "danger" }
  }
}

export const EUDR_DISCLAIMER =
  "Kết quả sàng lọc hỗ trợ due diligence, không phải xác nhận tuân thủ EUDR."

const EUDR_ERROR_MESSAGES: Record<string, string> = {
  PACKAGE_NOT_FOUND: "Không tìm thấy gói bằng chứng EUDR này.",
  REQUEST_NOT_FOUND: "Không tìm thấy yêu cầu chia sẻ giấy tờ gốc này.",
  INVALID_STATE:
    "Trạng thái gói bằng chứng không cho phép thực hiện thao tác này.",
  IMAGERY_EVIDENCE_REQUIRED:
    "Kết luận không phải phá rừng bắt buộc đính kèm ảnh vệ tinh lịch sử hoặc ảnh thực địa.",
  PLOT_NOT_FOUND: "Không tìm thấy lô đất được yêu cầu.",
  FILE_TOO_LARGE: "Tệp vượt quá dung lượng cho phép.",
  FILE_NOT_READY: "Tệp đang được kiểm tra an toàn. Vui lòng thử lại sau vài giây.",
  FILE_REJECTED: "Tệp không đạt kiểm tra an toàn. Vui lòng tải tệp khác.",
  ROLE_FORBIDDEN: "Tài khoản của bạn không có quyền thực hiện thao tác EUDR này.",
  VALIDATION_ERROR: "Thông tin EUDR chưa hợp lệ. Vui lòng kiểm tra lại.",
  VALIDATION_FAILED: "Thông tin EUDR chưa hợp lệ. Vui lòng kiểm tra lại.",
  UNAUTHORIZED: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  FORBIDDEN: "Bạn không có quyền thực hiện thao tác EUDR này.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu vừa xung đột với thao tác trước. Vui lòng tải lại trang.",
}

/** Rule C-06: map backend EUDR error codes to Vietnamese copy. */
export function eudrError(error: unknown): string {
  const { status, code } = parseApiError(error)
  if (code && EUDR_ERROR_MESSAGES[code]) return EUDR_ERROR_MESSAGES[code]
  if (status === 401) return EUDR_ERROR_MESSAGES.UNAUTHORIZED!
  if (status === 403) return EUDR_ERROR_MESSAGES.FORBIDDEN!
  if (status === 404) return "Không tìm thấy tài nguyên EUDR được yêu cầu."
  if (status === 409) {
    return "Trạng thái hồ sơ EUDR vừa thay đổi. Vui lòng tải lại trước khi thử lại."
  }
  if (status === 400 || status === 422) {
    return EUDR_ERROR_MESSAGES.VALIDATION_ERROR!
  }
  if (status >= 500) {
    return "Dịch vụ EUDR đang gặp sự cố. Vui lòng thử lại sau."
  }
  return "Không thể xử lý thao tác EUDR lúc này. Vui lòng kiểm tra kết nối và thử lại."
}
