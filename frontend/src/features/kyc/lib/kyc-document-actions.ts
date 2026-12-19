import { KYC_MAX_DOCUMENTS, type KycDocument } from "../api/kyc-documents"

export interface KycDocumentActions {
  canUpload: boolean
  canDelete: boolean
  canResubmit: boolean
  hasReadyBusinessLicense: boolean
  uploadBlockedReason: string | null
}

export interface KycReviewActions {
  canVerify: boolean
  verifyBlockedReason: string | null
}

const VERIFY_BLOCKED_REASON =
  "Chưa có giấy phép kinh doanh đã kiểm tra xong. Không thể duyệt hồ sơ."
const LIMIT_REACHED_REASON = "Đã đủ 10 giấy tờ. Xoá bớt để tải thêm."

export function getKycDocumentActions(
  profileStatus: string | null,
  documents: KycDocument[]
): KycDocumentActions {
  const editable = profileStatus === "PENDING" || profileStatus === "REJECTED"
  const hasReadyBusinessLicense = documents.some(
    (doc) => doc.type === "BUSINESS_LICENSE" && doc.status === "READY"
  )
  const canUpload = editable && documents.length < KYC_MAX_DOCUMENTS
  const canDelete = editable
  const canResubmit = profileStatus === "REJECTED" && hasReadyBusinessLicense
  const uploadBlockedReason =
    editable && !canUpload ? LIMIT_REACHED_REASON : null

  return {
    canUpload,
    canDelete,
    canResubmit,
    hasReadyBusinessLicense,
    uploadBlockedReason,
  }
}

export interface KycProfileBanner {
  variant: "warning" | "info" | "danger" | "success"
  message: string
}

export function getKycProfileBanner(
  profileStatus: string | null,
  hasReadyBusinessLicense: boolean
): KycProfileBanner | null {
  if (profileStatus === "PENDING") {
    return hasReadyBusinessLicense
      ? {
          variant: "info",
          message: "Đã đủ giấy tờ. Hồ sơ đang chờ Điều phối viên duyệt.",
        }
      : {
          variant: "warning",
          message:
            "Hồ sơ chưa thể được duyệt: chưa có giấy phép kinh doanh đã kiểm tra xong.",
        }
  }
  if (profileStatus === "REJECTED") {
    return {
      variant: "danger",
      message:
        'Hồ sơ bị từ chối. Bổ sung giấy tờ rồi bấm "Gửi lại hồ sơ".',
    }
  }
  if (profileStatus === "VERIFIED") {
    return {
      variant: "success",
      message:
        "Hồ sơ đã được duyệt. Giấy tờ được giữ làm bằng chứng và không thể thay đổi.",
    }
  }
  return null
}

export function isResubmitApplicable(profileStatus: string | null): boolean {
  return profileStatus === "REJECTED"
}

export function getKycReviewActions(
  documents: KycDocument[] | undefined
): KycReviewActions {
  const canVerify = Boolean(
    documents?.some(
      (doc) => doc.type === "BUSINESS_LICENSE" && doc.status === "READY"
    )
  )
  return {
    canVerify,
    verifyBlockedReason: canVerify ? null : VERIFY_BLOCKED_REASON,
  }
}
