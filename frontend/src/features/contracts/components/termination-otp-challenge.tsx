import { Button } from "@/shared/ui/button"
import { Deadline } from "@/shared/ui/deadline"
import { OTPInput } from "@/shared/ui/otp-input"
import type { TerminationOtpChallenge } from "../api/termination"
import { vietnamTime } from "../types/presentation"

interface TerminationOtpChallengeBoxProps {
  challenge: TerminationOtpChallenge
  otp: string
  expired: boolean
  busy: boolean
  now: number
  resendAfter: number
  onOtpChange: (value: string) => void
  onExpire: () => void
  onResendTick: () => void
  onResend: () => void
}

export function TerminationOtpChallengeBox({
  challenge,
  otp,
  expired,
  busy,
  now,
  resendAfter,
  onOtpChange,
  onExpire,
  onResendTick,
  onResend,
}: TerminationOtpChallengeBoxProps) {
  return (
    <div className="space-y-3 rounded-md border border-border bg-surface-subtle p-3.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-meta font-medium text-text-primary">
          Nhập mã OTP 6 số đã gửi qua email
        </p>
        <Deadline
          format="inline"
          key={challenge.otpId}
          seconds={Math.max(
            0,
            Math.ceil((Date.parse(challenge.expiresAt) - now) / 1000)
          )}
          onExpire={onExpire}
        />
      </div>
      <p className="text-caption text-text-secondary">
        {`Mã hết hạn lúc ${vietnamTime(challenge.expiresAt)}`}
      </p>
      <fieldset
        disabled={busy || expired}
        aria-label="Nhập mã OTP xác nhận chấm dứt"
      >
        <OTPInput
          value={otp}
          onChange={onOtpChange}
          className="gap-1 [&_input]:min-w-0 [&_input]:max-w-10 [&_input]:flex-1"
        />
      </fieldset>
      {expired ? (
        <p role="status" className="text-caption text-danger">
          Mã OTP đã hết hạn. Vui lòng yêu cầu gửi lại mã mới.
        </p>
      ) : null}
      <div className="flex flex-wrap items-center gap-3">
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={busy || Date.now() < resendAfter}
          onClick={onResend}
        >
          <span>Gửi lại mã</span>
        </Button>
        {resendAfter > now ? (
          <span className="inline-flex items-center gap-1.5 text-caption text-text-secondary">
            <span>Gửi lại sau</span>
            <Deadline
              format="inline"
              key={`resend-${resendAfter}`}
              seconds={Math.ceil((resendAfter - now) / 1000)}
              onExpire={onResendTick}
              className="text-caption"
            />
          </span>
        ) : null}
      </div>
    </div>
  )
}
