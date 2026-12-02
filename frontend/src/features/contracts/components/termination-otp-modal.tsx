import { useRef, useState } from "react"
import { useFreshLogin } from "@/features/auth"
import type { ActionConsentStatement } from "@/features/consents"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { useToast } from "@/shared/ui/toast"
import {
  confirmMutualTermination,
  executeTermination,
  initiateConfirmMutualTermination,
  initiateExecuteTermination,
  type TerminationOtpChallenge,
} from "../api/termination"
import type { TerminationRight } from "../types/contract"
import { contractError } from "../types/presentation"
import { TerminationConsentBlock } from "./termination-consent-block"
import { TerminationOtpChallengeBox } from "./termination-otp-challenge"

const RESEND_COOLDOWN_MS = 60_000

export type TerminationOtpModalTarget =
  | { kind: "confirm" }
  | { kind: "breach"; right: TerminationRight }

interface TerminationOtpModalProps {
  target: TerminationOtpModalTarget | null
  contractId: string
  contractHash: string | null | undefined
  validHash: boolean
  statementsPending: boolean
  statement: ActionConsentStatement | null
  onClose: () => void
  onRefresh: () => Promise<void>
}

export function TerminationOtpModal({
  target,
  contractId,
  contractHash,
  validHash,
  statementsPending,
  statement,
  onClose,
  onRefresh,
}: TerminationOtpModalProps) {
  const fresh = useFreshLogin()
  const toast = useToast()
  const [accepted, setAccepted] = useState(false)
  const [challenge, setChallenge] = useState<TerminationOtpChallenge | null>(
    null
  )
  const [otp, setOtp] = useState("")
  const [expired, setExpired] = useState(false)
  const [resendAfter, setResendAfter] = useState(0)
  const [now, setNow] = useState(Date.now)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const lock = useRef(false)
  const idempotencyKey = useRef<{ tag: string; key: string } | null>(null)

  function handleClose() {
    if (busy) return
    setError("")
    setAccepted(false)
    setChallenge(null)
    setOtp("")
    setExpired(false)
    setResendAfter(0)
    idempotencyKey.current = null
    onClose()
  }

  function getStableKey(tag: string) {
    if (idempotencyKey.current?.tag !== tag) {
      idempotencyKey.current = { tag, key: newIdempotencyKey() }
    }
    return idempotencyKey.current.key
  }

  async function runWithStepUp(
    step: "initiate" | "resend" | "verify",
    action: () => Promise<void>
  ) {
    if (!target || lock.current) return
    lock.current = true
    setBusy(true)
    setError("")
    const intent = {
      action:
        target.kind === "confirm"
          ? "confirm-mutual-termination"
          : "execute-breach-termination",
      contractId,
      step,
    }
    try {
      fresh.consumeIntent(intent.action)
      if (!(await fresh.ensureFreshLogin(intent))) return
      await action()
      idempotencyKey.current = null
    } catch (failure) {
      setError(contractError(failure))
      if (await fresh.handleStepUpError(failure, intent)) return
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) idempotencyKey.current = null
      if (status === 409) await onRefresh()
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  async function runInitiateOtp(isResend: boolean) {
    if (!target || !accepted || !statement || !validHash || !contractHash) return
    await runWithStepUp(isResend ? "resend" : "initiate", async () => {
      const key = isResend
        ? newIdempotencyKey()
        : getStableKey(
            target.kind === "breach"
              ? `initiate-breach:${target.right.attributionDecisionId}`
              : "initiate-confirm"
          )
      const nextChallenge =
        target.kind === "confirm"
          ? await initiateConfirmMutualTermination(
              contractId,
              {
                consentStatementVersion: statement.statementVersion,
                presentedContentHash: contractHash,
              },
              key
            )
          : await initiateExecuteTermination(
              contractId,
              {
                consentStatementVersion: statement.statementVersion,
                presentedContentHash: contractHash,
                attributionDecisionId: target.right.attributionDecisionId,
                breachCaseId: target.right.breachCaseId,
              },
              key
            )
      setChallenge(nextChallenge)
      setOtp("")
      setExpired(false)
      const ts = Date.now()
      setNow(ts)
      setResendAfter(ts + RESEND_COOLDOWN_MS)
      toast.add({
        title: "Đã gửi mã OTP xác nhận tới email của bạn",
        type: "info",
      })
    })
  }

  async function runVerifyOtp() {
    if (!target || !challenge) return
    if (Date.parse(challenge.expiresAt) <= Date.now()) {
      setExpired(true)
      return
    }
    if (!/^\d{6}$/.test(otp)) {
      setError("Nhập đủ 6 chữ số OTP.")
      return
    }
    await runWithStepUp("verify", async () => {
      const key = getStableKey(
        target.kind === "breach"
          ? `verify-breach:${challenge.otpId}`
          : `verify-confirm:${challenge.otpId}`
      )
      if (target.kind === "confirm") {
        await confirmMutualTermination(
          contractId,
          { otpId: challenge.otpId, otpCode: otp },
          key
        )
        toast.add({
          title: "Đã xác nhận chấm dứt hợp đồng theo thoả thuận",
          type: "success",
        })
      } else {
        await executeTermination(
          contractId,
          {
            terminationType: "TERMINATION_FOR_BREACH",
            attributionDecisionId: target.right.attributionDecisionId,
            breachCaseId: target.right.breachCaseId,
            otpId: challenge.otpId,
            otpCode: otp,
          },
          key
        )
        toast.add({
          title: "Đã thực hiện chấm dứt hợp đồng do vi phạm",
          type: "success",
        })
      }
      setAccepted(false)
      setChallenge(null)
      setOtp("")
      onClose()
      await onRefresh()
    })
  }

  const isBreach = target?.kind === "breach"
  const submitLabel = !challenge
    ? busy
      ? "Đang gửi mã…"
      : "Gửi mã OTP xác nhận"
    : busy
      ? "Đang xác nhận…"
      : target?.kind === "confirm"
        ? "Xác nhận chấm dứt"
        : "Thực hiện chấm dứt"

  return (
    <Modal
      open={target !== null}
      onOpenChange={(next) => !next && handleClose()}
      title={
        target?.kind === "confirm"
          ? "Xác nhận chấm dứt hợp đồng theo thoả thuận"
          : "Chấm dứt hợp đồng do vi phạm"
      }
      titleClassName={isBreach ? "text-danger" : undefined}
      footer={
        <>
          <Button variant="outline" disabled={busy} onClick={handleClose}>
            <span>Đóng</span>
          </Button>
          <Button
            variant={isBreach ? "destructive-solid" : "default"}
            disabled={
              !challenge
                ? busy || !accepted || !statement || !validHash
                : busy || expired || otp.length !== 6
            }
            onClick={() =>
              void (!challenge ? runInitiateOtp(false) : runVerifyOtp())
            }
          >
            <span>{submitLabel}</span>
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <TerminationConsentBlock
          mode={target?.kind ?? "confirm"}
          right={target?.kind === "breach" ? target.right : undefined}
          contractHash={contractHash}
          statementsPending={statementsPending}
          statement={statement}
          accepted={accepted}
          disabled={busy || Boolean(challenge)}
          onAcceptedChange={setAccepted}
        />
        {challenge ? (
          <TerminationOtpChallengeBox
            challenge={challenge}
            otp={otp}
            expired={expired}
            busy={busy}
            now={now}
            resendAfter={resendAfter}
            onOtpChange={setOtp}
            onExpire={() => setExpired(true)}
            onResendTick={() => setNow(Date.now())}
            onResend={() => void runInitiateOtp(true)}
          />
        ) : null}
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </div>
    </Modal>
  )
}
