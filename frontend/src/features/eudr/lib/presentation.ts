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
