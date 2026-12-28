import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Deadline } from "@/shared/ui/deadline"
import { OTPInput } from "@/shared/ui/otp-input"
import type { SigningSession } from "../hooks/signing-session"
import { vietnamTime } from "../types/presentation"
import { OTHER_PARTY } from "./signing-helpers"

interface SigningOtpSectionProps {
  role: "BUYER" | "SELLER" | null
  signed: boolean
  mySignedAt?: string
  hasOtherSignature: boolean
  session: SigningSession | null
  email: string | null
  challengeDeadline: number
  now: number
  otp: string
  busy: boolean
  expired: boolean
  allowed: boolean
  accepted: boolean
  error: string
  verificationPending: boolean
  onOtpChange: (value: string) => void
  onExpire: () => void
  onTick: () => void
  onAct: (kind: "initiate" | "resend" | "verify") => void
}

export function SigningOtpSection({
  role,
  signed,
  mySignedAt,
  hasOtherSignature,
  session,
  email,
  challengeDeadline,
  now,
  otp,
  busy,
  expired,
  allowed,
  accepted,
  error,
  verificationPending,
  onOtpChange,
  onExpire,
  onTick,
  onAct,
}: SigningOtpSectionProps) {
  if (signed) {
    return (
      <Banner variant="success">
        {mySignedAt
          ? `Bạn đã ký lúc ${vietnamTime(mySignedAt)}.`
          : "Bạn đã ký hợp đồng này."}{" "}
        {hasOtherSignature || !role
          ? "Hợp đồng đã đủ hai chữ ký và chờ khoá cọc để kích hoạt."
          : `Đang chờ ${OTHER_PARTY[role]} ký; khi đủ hai chữ ký, hợp đồng chờ khoá cọc để kích hoạt.`}
      </Banner>
    )
  }

  if (session?.challenge) {
    return (
      <div className="space-y-3">
        <p className="text-sm">
          {email ? `Đã gửi mã tới ${email}. ` : "Đã gửi mã tới email của bạn. "}
          Mã dùng được tới{" "}
          {vietnamTime(new Date(challengeDeadline).toISOString())}
        </p>
        <Deadline
          format="inline"
          key={session.challenge.otpId}
          seconds={Math.max(0, Math.ceil((challengeDeadline - now) / 1000))}
          onExpire={onExpire}
        />
        <fieldset
          disabled={busy || expired || !allowed}
          aria-label="Nhập mã OTP"
        >
          <OTPInput
            value={otp}
            onChange={onOtpChange}
            className="gap-1 [&_input]:min-w-0 [&_input]:flex-1 [&_input]:max-w-10"
          />
        </fieldset>
        {expired && !error && (
          <p role="status">Mã đã hết hạn. Bấm “Gửi lại mã” để nhận mã mới.</p>
        )}
        <div className="flex flex-wrap items-center gap-3 pt-1">
          <Button
            disabled={busy || expired || !allowed || otp.length !== 6}
            onClick={() => onAct("verify")}
            size="lg"
          >
            <span className="ms text-xl" aria-hidden="true">
              draw
            </span>
            <span>Xác nhận ký</span>
          </Button>
          <Button
            variant="outline"
            disabled={
              busy ||
              verificationPending ||
              !allowed ||
              Date.now() < session.resendAfter
            }
            onClick={() => onAct("resend")}
          >
            <span>Gửi lại mã</span>
          </Button>
          {session.resendAfter > now && (
            <span className="inline-flex items-center gap-1.5 text-caption text-text-secondary">
              <span>Gửi lại sau</span>
              <Deadline
                format="inline"
                key={`resend-${session.resendAfter}`}
                seconds={Math.ceil((session.resendAfter - now) / 1000)}
                onExpire={onTick}
                className="text-caption"
              />
            </span>
          )}
        </div>
      </div>
    )
  }

  return (
    <div className="space-y-2">
      <Button
        disabled={
          busy ||
          verificationPending ||
          !allowed ||
          !accepted ||
          !session ||
          Date.now() < session.resendAfter
        }
        onClick={() => onAct("initiate")}
        size="lg"
        className="w-full sm:w-auto sm:min-w-64"
      >
        <span className="ms text-xl" aria-hidden="true">
          draw
        </span>
        <span>{busy ? "Đang xử lý…" : "Ký hợp đồng"}</span>
      </Button>
      <p className="text-caption text-text-secondary">
        {allowed && !accepted
          ? "Tích vào ô xác nhận ở trên để ký hợp đồng."
          : "Bạn sẽ đăng nhập lại, rồi nhập mã OTP gửi về email."}
      </p>
      {session && session.resendAfter > now && (
        <Deadline
          format="inline"
          key={`retry-${session.resendAfter}`}
          seconds={Math.max(0, Math.ceil((session.resendAfter - now) / 1000))}
          onExpire={onTick}
          className="text-sm"
        />
      )}
    </div>
  )
}
