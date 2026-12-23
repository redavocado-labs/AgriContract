import { useState } from "react"

import type { DisputeExitIntent, MilestoneDetail } from "../api/milestones"
import type { ActionStatement } from "@/features/consents"
import { useDisputeOtp } from "../hooks/use-dispute-otp"
import { ConsentCheckbox, ServerDeadline } from "./milestone-parts"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Deadline } from "@/shared/ui/deadline"
import { OTPInput } from "@/shared/ui/otp-input"
import { Stepper } from "@/shared/ui/stepper"
import { useToast } from "@/shared/ui/toast"

export function DisputeOtp({
  detail,
  intent,
  hash,
  statement,
  success,
  onDone,
}: {
  detail: MilestoneDetail
  intent: DisputeExitIntent
  hash: string
  statement: ActionStatement
  success: string
  onDone: () => void
}) {
  const flow = useDisputeOtp(detail, intent, hash, statement.version)
  const toast = useToast()
  const [accepted, setAccepted] = useState(false)
  const [code, setCode] = useState("")
  const [expiredId, setExpiredId] = useState<string>()
  const [now, setNow] = useState(Date.now)
  const challenge = flow.challenge
  const expired =
    !!challenge &&
    (expiredId === challenge.otpId || Date.parse(challenge.expiresAt) <= now)

  async function send() {
    if (!accepted || flow.busy) return
    setCode("")
    await flow.send()
    setNow(Date.now())
  }
  async function verify() {
    if (!accepted || expired || !/^\d{6}$/.test(code)) return
    if (await flow.verify(code)) {
      toast.add({ title: success, type: "success" })
      onDone()
    }
  }
  return (
    <div className="space-y-3 border-t border-border pt-4">
      <Stepper
        steps={["Xem và đồng ý", "Xác thực", "Nhập OTP"]}
        currentStep={challenge ? 3 : accepted ? 2 : 1}
      />
      <ConsentCheckbox
        statement={statement}
        hash={hash}
        checked={accepted}
        onChange={setAccepted}
        disabled={flow.busy || !!challenge}
      />
      {flow.error && (
        <Banner role="alert" variant="danger">
          {flow.error}
        </Banner>
      )}
      {challenge && (
        <div className="space-y-3">
          <p className="text-sm">Nhập mã OTP được gửi đến email của bạn.</p>
          <ServerDeadline
            key={challenge.otpId}
            label="Hạn nhập OTP"
            closesAt={challenge.expiresAt}
            onExpire={() => setExpiredId(challenge.otpId)}
          />
          <fieldset disabled={flow.busy || expired} aria-label="Nhập mã OTP">
            <OTPInput
              value={code}
              onChange={setCode}
              className="gap-1 [&_input]:min-w-0 [&_input]:max-w-10 [&_input]:flex-1"
            />
          </fieldset>
          <Button
            disabled={flow.busy || expired || code.length !== 6}
            onClick={() => void verify()}
          >
            Xác nhận OTP
          </Button>
        </div>
      )}
      <Button
        variant={challenge ? "outline" : "default"}
        disabled={
          !accepted ||
          !statement.version ||
          flow.busy ||
          flow.complete ||
          now < flow.resendAt
        }
        onClick={() => void send()}
      >
        {challenge ? "Gửi lại mã" : "Gửi mã OTP"}
      </Button>
      {now < flow.resendAt && (
        <Deadline
          format="inline"
          key={flow.resendAt}
          seconds={Math.ceil((flow.resendAt - now) / 1000)}
          onExpire={() => setNow(Date.now())}
          className="text-sm"
        />
      )}
    </div>
  )
}
