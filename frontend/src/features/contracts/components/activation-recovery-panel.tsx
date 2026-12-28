import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useFreshLogin } from "@/features/auth"
import { StatementUnavailable, useActionStatement } from "@/features/consents"
import { newIdempotencyKey } from "@/shared/api/client"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { Deadline } from "@/shared/ui/deadline"
import { OTPInput } from "@/shared/ui/otp-input"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  initiateActivationCancel,
  verifyActivationCancel,
  withdrawActivationCancel,
} from "../api/activation"
import { getActionConsent } from "../api/capabilities"
import type { Contract } from "../types/contract"
import {
  contractError,
  participantRole,
  vietnamTime,
} from "../types/presentation"

export function ActivationRecoveryPanel({ contract }: { contract: Contract }) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const recovery = contract.activationRecovery
  const statement = useActionStatement(role && `CANCEL_ACTIVATION_AS_${role}`)
  const consent = getActionConsent("CANCEL_ACTIVATION", contract, role, statement)
  const fresh = useFreshLogin(300)
  const cache = useQueryClient()
  const toast = useToast()

  const [accepted, setAccepted] = useState(false)
  const [challenge, setChallenge] = useState<{
    otpId: string
    expiresAt: string
  } | null>(null)
  const [otp, setOtp] = useState("")
  const [issuedAt, setIssuedAt] = useState(Date.now)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  if (
    !recovery &&
    contract.status !== "ACTIVATION_FAILED" &&
    contract.status !== "ACTIVATION_REFUND_PENDING"
  ) {
    return null
  }

  const requestedBy = recovery?.cancelRequestedBy ?? []
  const alreadyRequested = role != null && requestedBy.includes(role)
  const canRequest =
    contract.status === "SIGNED" &&
    role != null &&
    Boolean(contract.hash) &&
    !alreadyRequested
  const canWithdraw = contract.status === "SIGNED" && alreadyRequested

  async function refreshContract() {
    if (!userId) return
    await Promise.allSettled([
      cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
      cache.invalidateQueries({ queryKey: ["contracts", userId] }),
    ])
  }

  async function startCancel() {
    if (!canRequest || !accepted || !role || !consent || busy) return
    setError("")
    const intent = {
      action: "cancel-activation",
      contractId: contract.id,
      step: "initiate",
    }
    fresh.consumeIntent("cancel-activation")
    if (!(await fresh.ensureFreshLogin(intent))) return
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    setBusy(true)
    try {
      const next = await initiateActivationCancel(
        contract.id,
        {
          requesterRole: role,
          consentStatementVersion: consent.version,
          presentedContentHash: consent.contentHash,
        },
        keyRef.current
      )
      keyRef.current = undefined
      setIssuedAt(Date.now())
      setChallenge(next)
      setOtp("")
    } catch (failure) {
      keyRef.current = undefined
      setError(contractError(failure))
      await fresh.handleStepUpError(failure, intent)
    } finally {
      setBusy(false)
    }
  }

  async function confirmCancel() {
    if (!challenge || otp.length !== 6 || busy) return
    setError("")
    const intent = {
      action: "cancel-activation",
      contractId: contract.id,
      step: "verify",
    }
    if (!(await fresh.ensureFreshLogin(intent))) return
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    setBusy(true)
    try {
      await verifyActivationCancel(
        contract.id,
        { otpId: challenge.otpId, otpCode: otp },
        keyRef.current
      )
      keyRef.current = undefined
      setChallenge(null)
      setOtp("")
      setAccepted(false)
      toast.add({
        title: "Đã ghi nhận yêu cầu huỷ do lỗi khoá cọc",
        type: "success",
      })
      await refreshContract()
    } catch (failure) {
      keyRef.current = undefined
      setError(contractError(failure))
      await fresh.handleStepUpError(failure, intent)
    } finally {
      setBusy(false)
    }
  }

  async function withdrawRequest() {
    if (!canWithdraw || busy) return
    setError("")
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    setBusy(true)
    try {
      await withdrawActivationCancel(contract.id, keyRef.current)
      keyRef.current = undefined
      toast.add({ title: "Đã rút yêu cầu huỷ hợp đồng", type: "info" })
      await refreshContract()
    } catch (failure) {
      keyRef.current = undefined
      setError(contractError(failure))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section
      aria-label="Khôi phục kích hoạt hợp đồng"
      className="space-y-4 rounded-md border border-border bg-surface p-4"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-h2 font-bold text-text-primary">Xử lý lỗi khoá tiền cọc (BF-03)</h2>
        {requestedBy.length > 0 && (
          <div className="flex flex-wrap gap-2">
            {requestedBy.map((party) => (
              <StatusBadge key={party} variant="warning">
                {party === "BUYER"
                  ? "Bên mua đã xin huỷ"
                  : "Bên bán đã xin huỷ"}
              </StatusBadge>
            ))}
          </div>
        )}
      </div>

      {recovery && (
        <dl className="grid gap-3 sm:grid-cols-2 text-sm">
          <div className="rounded-sm border border-border bg-page-bg px-3 py-2">
            <dt className="text-xs text-text-secondary">
              Thời điểm khoá cọc thất bại
            </dt>
            <dd className="mt-1 text-text-primary">
              {vietnamTime(recovery.depositLockFailedAt)}
            </dd>
          </div>
          <div className="rounded-sm border border-border bg-page-bg px-3 py-2">
            <dt className="text-xs text-text-secondary">
              Mốc được phép huỷ một phía
            </dt>
            <dd className="mt-1 text-text-primary">
              {vietnamTime(recovery.oneSidedCancelAllowedFrom)}
            </dd>
          </div>
        </dl>
      )}

      {contract.status === "ACTIVATION_REFUND_PENDING" && (
        <Banner variant="info">
          Yêu cầu huỷ đã đủ điều kiện và đang hoàn tiền cọc về đúng chủ.
        </Banner>
      )}
      {contract.status === "ACTIVATION_FAILED" && (
        <Banner variant="danger">
          Hợp đồng đã chấm dứt do khoá tiền cọc thất bại; các khoản cọc đã khoá được hoàn trả không phạt.
        </Banner>
      )}

      {canWithdraw && (
        <div className="space-y-3">
          <Banner variant="warning">
            Bạn đã gửi yêu cầu huỷ hợp đồng. Có thể rút lại trước khi hệ thống bắt đầu hoàn cọc.
          </Banner>
          <Button
            type="button"
            variant="outline"
            disabled={busy}
            onClick={() => void withdrawRequest()}
          >
            {busy ? "Đang rút…" : "Rút yêu cầu huỷ"}
          </Button>
        </div>
      )}

      {canRequest && !consent && <StatementUnavailable statement={statement} />}
      {canRequest && consent && (
        <div className="space-y-3 border-t-[0.5px] border-border pt-3">
          <ContentHashDisplay hash={consent.contentHash} />
          <p className="rounded-sm border border-border bg-page-bg p-3 text-sm text-text-primary">
            {consent.text}
          </p>
          <Checkbox
            checked={accepted}
            disabled={busy || Boolean(challenge)}
            onCheckedChange={(next) => setAccepted(Boolean(next))}
            label="Tôi đã đọc và đồng ý yêu cầu huỷ hợp đồng do khoá cọc thất bại"
          />
          {!challenge ? (
            <Button
              type="button"
              variant="destructive-solid"
              disabled={!accepted || busy}
              onClick={() => void startCancel()}
            >
              {busy ? "Đang gửi mã OTP…" : "Xin huỷ hợp đồng (nhận OTP)"}
            </Button>
          ) : (
            <div className="space-y-3 rounded-sm border border-border bg-page-bg p-3">
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-text-secondary">
                <span>Nhập mã OTP 6 chữ số đã gửi về email của bạn</span>
                <Deadline format="inline"
                  seconds={Math.max(
                    0,
                    Math.floor((Date.parse(challenge.expiresAt) - issuedAt) / 1000)
                  )}
                />
              </div>
              <OTPInput value={otp} onChange={setOtp} />
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="destructive-solid"
                  disabled={otp.length !== 6 || busy}
                  onClick={() => void confirmCancel()}
                >
                  {busy ? "Đang xác nhận…" : "Xác nhận huỷ bằng OTP"}
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  disabled={busy}
                  onClick={() => {
                    setChallenge(null)
                    setOtp("")
                  }}
                >
                  Huỷ thao tác
                </Button>
              </div>
            </div>
          )}
        </div>
      )}

      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}
    </section>
  )
}
