import { StatementUnavailable, type ActionStatement } from "@/features/consents"
import { Banner } from "@/shared/ui/banner"
import { Checkbox } from "@/shared/ui/checkbox"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { vietnamTime } from "../types/presentation"

interface SigningStatusBannersProps {
  role: "BUYER" | "SELLER" | null
  resumeSameTerms: boolean | null
  signed: boolean
  canCreateOrSign: boolean
  emailVerified: boolean
  otherSignedAt?: string
  statement: ActionStatement
  consent: { text: string; version: string } | null
  accepted: boolean
  allowed: boolean
  busy: boolean
  contentHash?: string | null
  error: string
  verificationPending: boolean
  onAcceptedChange: (next: boolean) => void
  onCheckStatus: () => void
}

export function SigningStatusBanners({
  role,
  resumeSameTerms,
  signed,
  canCreateOrSign,
  emailVerified,
  otherSignedAt,
  statement,
  consent,
  accepted,
  allowed,
  busy,
  contentHash,
  error,
  verificationPending,
  onAcceptedChange,
  onCheckStatus,
}: SigningStatusBannersProps) {
  return (
    <>
      {resumeSameTerms === false && !signed && (
        <Banner variant="warning">
          Điều khoản đã thay đổi trong lúc bạn đăng nhập lại nên chưa gửi mã. Hãy
          đọc lại điều khoản rồi bấm “Ký hợp đồng”.
        </Banner>
      )}
      {!canCreateOrSign && (
        <Banner variant="warning">
          Chỉ hồ sơ đã xác minh và đúng vai trò bên tham gia mới được ký.
        </Banner>
      )}
      {canCreateOrSign && !emailVerified && (
        <Banner variant="warning">
          Email nhận OTP chưa được xác minh. Xác minh email trong Hồ sơ doanh
          nghiệp trước khi ký.
        </Banner>
      )}
      {!signed && otherSignedAt && role && (
        <Banner variant="info">
          {role === "BUYER" ? "Bên bán" : "Bên mua"} đã ký lúc{" "}
          {vietnamTime(otherSignedAt)}. Hợp đồng đang chờ bạn ký.
        </Banner>
      )}
      {role && contentHash && !consent && !signed && (
        <StatementUnavailable statement={statement} />
      )}
      {consent && !signed && (
        <div className="space-y-2">
          <Checkbox
            label={consent.text}
            checked={accepted}
            disabled={!allowed || busy}
            onCheckedChange={onAcceptedChange}
          />
          <p className="text-xs text-text-secondary">
            Phiên bản cam kết: {consent.version}
          </p>
        </div>
      )}
      {contentHash && (
        <div className="space-y-1.5 rounded-md border border-border-soft bg-surface-subtle p-3">
          <p className="text-caption font-medium text-text-secondary">
            Mã vân tay nội dung hợp đồng (SHA-256)
          </p>
          <ContentHashDisplay
            className="max-w-full break-all"
            hash={contentHash}
          />
        </div>
      )}
      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}
      {verificationPending && !busy && (
        <Banner
          variant="warning"
          role="status"
          actionLabel="Kiểm tra trạng thái hợp đồng"
          onAction={onCheckStatus}
        >
          Chưa xác nhận được kết quả ký. Nếu mã hiện tại còn hạn, có thể kiểm tra
          lại với cùng mã trong phiên này. Nếu đã rời phiên hoặc mã hết hạn,
          hãy kiểm tra trạng thái hợp đồng và liên hệ bộ phận hỗ trợ.
        </Banner>
      )}
    </>
  )
}
