import { parseApiError } from "@/shared/api/errors"
import type {
  ConsentCode,
  ConsentRecord,
  ConsentScopeType,
} from "../api/consents"

export const CONSENT_CODE_META: Record<
  ConsentCode,
  { title: string; summary: string }
> = {
  TERMS_OF_USE: {
    title: "Điều khoản sử dụng nền tảng",
    summary:
      "Chấp thuận quy chế giao dịch, ký quỹ trung gian, giám định độc lập và cơ chế giải quyết tranh chấp trên AgriContract.",
  },
  TAX_LOOKUP: {
    title: "Đối chiếu thông tin mã số thuế",
    summary:
      "Cho phép hệ thống đối chiếu thông tin công khai từ cổng thông tin thuế khi xác minh hồ sơ doanh nghiệp hoặc hợp tác xã.",
  },
  RFQ_AUTO_INTRODUCTION: {
    title: "Tự động giới thiệu nguồn hàng theo nhu cầu mua",
    summary:
      "Cho phép nền tảng kết nối nhu cầu mua của tổ chức với các bên bán phù hợp về vùng trồng, tiêu chuẩn và sản lượng.",
  },
  LISTING_AUTO_INTRODUCTION: {
    title: "Tự động giới thiệu tin bán tới bên mua phù hợp",
    summary:
      "Cho phép nền tảng giới thiệu tin mở bán của tổ chức tới các bên mua đang tìm nguồn cà phê tương ứng.",
  },
  SHARE_ORIGINAL_DOCUMENTS: {
    title: "Chia sẻ bản gốc giấy tờ vùng trồng theo hợp đồng",
    summary:
      "Cho phép tạo gói bổ sung chứa bản gốc giấy tờ sử dụng đất trong gói bằng chứng EUDR gửi đối tác hợp đồng.",
  },
}

export const CONSENT_SCOPE_LABEL: Record<ConsentScopeType, string> = {
  PLATFORM: "Toàn nền tảng",
  ORGANIZATION_APPLICATION: "Hồ sơ tổ chức",
  RFQ: "Nhu cầu mua (RFQ)",
  LISTING: "Tin mở bán",
  CONTRACT: "Hợp đồng",
}

export function consentActionMeta(action: ConsentRecord["action"]): {
  label: string
  variant: "success" | "neutral"
} {
  return action === "GRANTED"
    ? { label: "Đã bật đồng ý", variant: "success" }
    : { label: "Đã rút đồng ý", variant: "neutral" }
}

export function consentErrorMessage(failure: unknown): string {
  const { status, code } = parseApiError(failure)
  if (code === "TERMS_OF_USE_CANNOT_BE_WITHDRAWN") {
    return "Không thể rút đồng ý Điều khoản sử dụng khi tài khoản đang hoạt động."
  }
  if (status === 409) {
    return "Nội dung cam kết đã có phiên bản mới hoặc trạng thái không cho phép thay đổi. Vui lòng tải lại."
  }
  if (status === 403) {
    return "Tài khoản hiện tại không có quyền thay đổi mục đồng ý này."
  }
  return "Không thể cập nhật trạng thái đồng ý lúc này. Vui lòng thử lại."
}
