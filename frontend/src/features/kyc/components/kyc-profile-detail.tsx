import { useState } from "react"
import { ROLE_LABELS, type AppRole } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { Modal } from "@/shared/ui/modal"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { kycErrorMessage, type AdminUserProfile } from "../api/kyc"
import { useRejectKycUser, useVerifyKycUser } from "../hooks/use-kyc"
import { useKycDocumentsForReview } from "../hooks/use-kyc-documents"
import { getKycReviewActions } from "../lib/kyc-document-actions"
import { KycReviewDocuments } from "./kyc-review-documents"
import { kycStatusMeta } from "./kyc-status-meta"

export function KycProfileDetail({ profile }: { profile: AdminUserProfile }) {
  const toast = useToast()
  const verify = useVerifyKycUser()
  const reject = useRejectKycUser()
  const documentsQuery = useKycDocumentsForReview(profile.userId)
  const reviewActions = getKycReviewActions(documentsQuery.data)

  const [noExpiry, setNoExpiry] = useState(true)
  const [expiryDate, setExpiryDate] = useState("")
  const [actionError, setActionError] = useState("")
  const [rejectOpen, setRejectOpen] = useState(false)
  const [rejectReason, setRejectReason] = useState("")

  const badge = kycStatusMeta[profile.verificationStatus]
  const roleLabel =
    ROLE_LABELS[profile.role as AppRole] ?? profile.role ?? "Chưa xác định"
  const busy = verify.isPending || reject.isPending

  async function handleVerify() {
    setActionError("")
    let authorizationExpiresAt: string | null = null
    if (!noExpiry) {
      if (!expiryDate) {
        setActionError("Vui lòng chọn ngày hết hạn ủy quyền hoặc tick Không thời hạn.")
        return
      }
      const parsed = new Date(`${expiryDate}T23:59:59+07:00`)
      if (Number.isNaN(parsed.getTime()) || parsed.getTime() <= Date.now()) {
        setActionError("Ngày hết hạn ủy quyền phải nằm ở tương lai.")
        return
      }
      authorizationExpiresAt = parsed.toISOString()
    }
    try {
      await verify.mutateAsync({
        userId: profile.userId,
        authorizationExpiresAt,
      })
      toast.add({
        title: `Đã duyệt hồ sơ ${profile.organizationName || profile.userId}`,
        type: "success",
      })
    } catch (failure) {
      setActionError(kycErrorMessage(failure))
    }
  }

  async function handleReject() {
    setActionError("")
    if (!rejectReason.trim()) {
      setActionError("Vui lòng nhập lý do từ chối hồ sơ.")
      return
    }
    try {
      await reject.mutateAsync({
        userId: profile.userId,
        reason: rejectReason.trim(),
      })
      setRejectOpen(false)
      setRejectReason("")
      toast.add({
        title: `Đã từ chối hồ sơ ${profile.organizationName || profile.userId}`,
        type: "info",
      })
    } catch (failure) {
      setActionError(kycErrorMessage(failure))
    }
  }

  const fields: [string, string][] = [
    ["Tên tổ chức", profile.organizationName || "Chưa có thông tin"],
    ["Vai trò", roleLabel],
    ["Mã tài khoản", profile.userId],
    ["Email liên hệ", profile.email || "Chưa có thông tin"],
    ["Số điện thoại", profile.phone || "Chưa có thông tin"],
    [
      "Hạn giấy ủy quyền",
      profile.authorizationExpiresAt
        ? vietnamTime(profile.authorizationExpiresAt)
        : "Không giới hạn hoặc chưa thiết lập",
    ],
    [
      "Thời điểm duyệt",
      profile.verifiedAt ? vietnamTime(profile.verifiedAt) : "Chưa duyệt",
    ],
    ["Người duyệt", profile.verifiedByActorId || "Chưa có"],
  ]

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="break-words text-lg font-medium text-text-primary">
            {profile.organizationName || "Hồ sơ chưa có tên tổ chức"}
          </h2>
          <p className="mt-0.5 break-all font-mono text-xs text-text-secondary">
            {profile.userId}
          </p>
        </div>
        <StatusBadge variant={badge.variant}>{badge.label}</StatusBadge>
      </div>

      {profile.verificationStatus === "REJECTED" && profile.rejectionReason && (
        <Banner variant="danger">
          Lý do từ chối: {profile.rejectionReason}
        </Banner>
      )}

      <dl className="grid gap-3 sm:grid-cols-2">
        {fields.map(([label, value]) => (
          <div key={label} className="rounded-sm border border-border bg-page-bg px-3 py-2.5">
            <dt className="text-xs text-text-secondary">{label}</dt>
            <dd className="mt-1 break-all text-sm text-text-primary">{value}</dd>
          </div>
        ))}
      </dl>

      <KycReviewDocuments
        userId={profile.userId}
        documentsQuery={documentsQuery}
      />

      {actionError && (
        <Banner role="alert" variant="danger">
          {actionError}
        </Banner>
      )}

      {profile.verificationStatus === "PENDING" && (
        <div className="space-y-4 border-t-[0.5px] border-border pt-4">
          <h3 className="text-sm font-medium text-text-primary">
            Quyết định thẩm định KYC
          </h3>
          <div className="space-y-3">
            <Checkbox
              checked={noExpiry}
              onCheckedChange={(checked) => setNoExpiry(Boolean(checked))}
              label="Giấy ủy quyền không có ngày hết hạn (gửi null)"
            />
            {!noExpiry && (
              <TextInput
                id="kyc-auth-expiry"
                type="date"
                label="Ngày hết hạn ủy quyền (giờ Việt Nam)"
                value={expiryDate}
                disabled={busy}
                onChange={(event) => setExpiryDate(event.target.value)}
                containerClassName="max-w-xs"
              />
            )}
          </div>
          {!reviewActions.canVerify && reviewActions.verifyBlockedReason ? (
            <Banner variant="warning">
              {reviewActions.verifyBlockedReason}
            </Banner>
          ) : null}
          <div className="flex flex-wrap gap-3">
            <Button
              type="button"
              disabled={busy || !reviewActions.canVerify}
              onClick={() => void handleVerify()}
            >
              {verify.isPending ? "Đang duyệt…" : "Duyệt hồ sơ"}
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={busy}
              onClick={() => {
                setActionError("")
                setRejectOpen(true)
              }}
            >
              Từ chối hồ sơ
            </Button>
          </div>
        </div>
      )}

      <Modal
        open={rejectOpen}
        onOpenChange={setRejectOpen}
        size="sm"
        title="Từ chối hồ sơ KYC"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={reject.isPending}
              onClick={() => setRejectOpen(false)}
            >
              Đóng
            </Button>
            <Button
              type="button"
              variant="destructive-solid"
              disabled={reject.isPending || !rejectReason.trim()}
              onClick={() => void handleReject()}
            >
              {reject.isPending ? "Đang gửi…" : "Xác nhận từ chối"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <p>
            Nhập lý do từ chối để lưu vết thẩm định và hiển thị cho doanh nghiệp.
          </p>
          <Textarea
            id="kyc-reject-reason"
            label="Lý do từ chối"
            required
            rows={4}
            placeholder="Ví dụ: Thiếu giấy ủy quyền người đại diện hợp lệ."
            value={rejectReason}
            disabled={reject.isPending}
            onChange={(event) => setRejectReason(event.target.value)}
          />
        </div>
      </Modal>
    </div>
  )
}
