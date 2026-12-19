import { describe, expect, it, vi } from "vitest"

vi.mock("@/shared/api/client", () => ({ apiClient: {} }))

import {
  KYC_MAX_DOCUMENTS,
  kycDocumentFileName,
  type KycDocument,
} from "@/features/kyc/api/kyc-documents"
import {
  getKycDocumentActions,
  getKycProfileBanner,
  getKycReviewActions,
  isResubmitApplicable,
} from "@/features/kyc/lib/kyc-document-actions"
import { formatBytes } from "@/features/kyc/lib/kyc-document-presentation"

function doc(overrides: Partial<KycDocument> = {}): KycDocument {
  return {
    documentId: "doc-1",
    type: "BUSINESS_LICENSE",
    contentType: "application/pdf",
    sizeBytes: 1024 * 850,
    status: "READY",
    uploadedAt: "2026-12-19T08:00:00Z",
    ...overrides,
  }
}

describe("getKycDocumentActions", () => {
  it("allows upload and delete for PENDING profiles under 10 documents", () => {
    const actions = getKycDocumentActions("PENDING", [
      doc({ status: "PROCESSING" }),
    ])
    expect(actions).toEqual({
      canUpload: true,
      canDelete: true,
      canResubmit: false,
      hasReadyBusinessLicense: false,
      uploadBlockedReason: null,
    })
  })

  it("detects READY business license for PENDING profiles", () => {
    const actions = getKycDocumentActions("PENDING", [
      doc({ type: "OTHER", status: "READY" }),
      doc({ documentId: "doc-2", type: "BUSINESS_LICENSE", status: "READY" }),
    ])
    expect(actions.hasReadyBusinessLicense).toBe(true)
    expect(actions.canUpload).toBe(true)
    expect(actions.canResubmit).toBe(false)
  })

  it("blocks upload with exact Vietnamese caption when 10 documents exist", () => {
    const tenDocs = Array.from({ length: KYC_MAX_DOCUMENTS }, (_, i) =>
      doc({ documentId: `doc-${i}` })
    )
    const actions = getKycDocumentActions("PENDING", tenDocs)
    expect(actions.canUpload).toBe(false)
    expect(actions.canDelete).toBe(true)
    expect(actions.uploadBlockedReason).toBe(
      "Đã đủ 10 giấy tờ. Xoá bớt để tải thêm."
    )
  })

  it("enables resubmit only for REJECTED profiles with a READY business license", () => {
    expect(
      getKycDocumentActions("REJECTED", [
        doc({ type: "BUSINESS_LICENSE", status: "PROCESSING" }),
        doc({ documentId: "doc-2", type: "OTHER", status: "READY" }),
      ])
    ).toMatchObject({
      canUpload: true,
      canDelete: true,
      canResubmit: false,
      hasReadyBusinessLicense: false,
    })

    expect(
      getKycDocumentActions("REJECTED", [
        doc({ type: "BUSINESS_LICENSE", status: "READY" }),
      ])
    ).toMatchObject({
      canUpload: true,
      canDelete: true,
      canResubmit: true,
      hasReadyBusinessLicense: true,
    })
  })

  it("disables upload, delete and resubmit for VERIFIED and null profiles with no blocked caption", () => {
    for (const status of ["VERIFIED", null, "UNKNOWN"] as const) {
      const actions = getKycDocumentActions(status, [doc()])
      expect(actions).toEqual({
        canUpload: false,
        canDelete: false,
        canResubmit: false,
        hasReadyBusinessLicense: true,
        uploadBlockedReason: null,
      })
    }
  })
})

describe("getKycProfileBanner and isResubmitApplicable", () => {
  it("returns the matching banner per profile status and license readiness", () => {
    expect(getKycProfileBanner("PENDING", false)).toEqual({
      variant: "warning",
      message:
        "Hồ sơ chưa thể được duyệt: chưa có giấy phép kinh doanh đã kiểm tra xong.",
    })
    expect(getKycProfileBanner("PENDING", true)).toEqual({
      variant: "info",
      message: "Đã đủ giấy tờ. Hồ sơ đang chờ Điều phối viên duyệt.",
    })
    expect(getKycProfileBanner("REJECTED", false)).toEqual({
      variant: "danger",
      message:
        'Hồ sơ bị từ chối. Bổ sung giấy tờ rồi bấm "Gửi lại hồ sơ".',
    })
    expect(getKycProfileBanner("VERIFIED", true)).toEqual({
      variant: "success",
      message:
        "Hồ sơ đã được duyệt. Giấy tờ được giữ làm bằng chứng và không thể thay đổi.",
    })
    expect(getKycProfileBanner(null, false)).toBeNull()
  })

  it("only enables resubmit section for REJECTED profiles", () => {
    expect(isResubmitApplicable("REJECTED")).toBe(true)
    expect(isResubmitApplicable("PENDING")).toBe(false)
    expect(isResubmitApplicable("VERIFIED")).toBe(false)
    expect(isResubmitApplicable(null)).toBe(false)
  })
})

describe("getKycReviewActions", () => {
  it("blocks verification when documents are undefined, empty, or lack READY BUSINESS_LICENSE", () => {
    const blocked = {
      canVerify: false,
      verifyBlockedReason:
        "Chưa có giấy phép kinh doanh đã kiểm tra xong. Không thể duyệt hồ sơ.",
    }
    expect(getKycReviewActions(undefined)).toEqual(blocked)
    expect(getKycReviewActions([])).toEqual(blocked)
    expect(
      getKycReviewActions([
        doc({ type: "BUSINESS_LICENSE", status: "PROCESSING" }),
        doc({ documentId: "doc-2", type: "BUSINESS_LICENSE", status: "FAILED" }),
        doc({
          documentId: "doc-3",
          type: "AUTHORIZATION_LETTER",
          status: "READY",
        }),
      ])
    ).toEqual(blocked)
  })

  it("allows verification when at least one BUSINESS_LICENSE is READY", () => {
    expect(
      getKycReviewActions([doc({ type: "BUSINESS_LICENSE", status: "READY" })])
    ).toEqual({
      canVerify: true,
      verifyBlockedReason: null,
    })
  })
})

describe("presentation helpers", () => {
  it("formats bytes in vi-VN units", () => {
    expect(formatBytes(512)).toBe("512 B")
    expect(formatBytes(850 * 1024)).toBe("850 KB")
    expect(formatBytes(Math.round(2.4 * 1024 * 1024))).toBe("2,4 MB")
  })

  it("builds fallback filenames when fileName is absent", () => {
    expect(
      kycDocumentFileName(
        doc({
          documentId: "abc-123",
          type: "BUSINESS_LICENSE",
          contentType: "application/pdf",
        })
      )
    ).toBe("business-license-abc-123.pdf")
    expect(
      kycDocumentFileName(
        doc({
          documentId: "def-456",
          type: "AUTHORIZATION_LETTER",
          contentType: "image/jpeg",
        })
      )
    ).toBe("authorization-letter-def-456.jpg")
    expect(
      kycDocumentFileName(
        doc({
          documentId: "ghi-789",
          type: "OTHER",
          contentType: "image/png",
          fileName: "chung-tu.png",
        })
      )
    ).toBe("chung-tu.png")
  })
})
