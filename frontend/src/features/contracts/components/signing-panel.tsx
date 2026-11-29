import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useFreshLogin } from "@/features/auth"
import { useOrganizationPermissions } from "@/features/organization"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { OTPInput } from "@/shared/ui/otp-input"
import { Countdown } from "@/shared/ui/countdown"
import { Stepper } from "@/shared/ui/stepper"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { parseApiError } from "@/shared/api/errors"
import { useRecoverableWrite } from "@/shared/api/operation-recovery"
import { getSigningConsent } from "../api/capabilities"
import { getContract } from "../api/contracts"
import { validConsent } from "../api/signing"
import { SigningSession } from "../hooks/signing-session"
import {
  contractError,
  participantRole,
  replacementConflictError,
  vietnamTime,
} from "../types/presentation"
import type { Contract } from "../types/contract"

const SIGNING_PROTOCOL_CODES = new Set([
  "PRESENTED_CONTENT_HASH_MISMATCH",
  "OTP_TERMS_CHANGED",
  "CONSENT_STATEMENT_OUTDATED",
  "CONTRACT_ALREADY_SIGNED_BY_ACTOR",
  "CONTRACT_HAS_NO_COFFEE_TERMS",
  "COUNTERPARTY_NOT_ELIGIBLE",
  "OTP_CHALLENGE_NOT_FOUND",
  "OTP_CONTRACT_MISMATCH",
  "OTP_LOCKED",
  "OTP_ALREADY_USED",
  "OTP_INVALID",
  "OTP_EXPIRED",
  "OTP_ATTEMPTS_EXHAUSTED",
  "OTP_CHALLENGE_NOT_ACTIVE",
  "OTP_RESEND_TOO_SOON",
  "OTP_RESEND_LIMIT_REACHED",
  "IDEMPOTENCY_KEY_REUSED",
])

export function SigningPanel({
  contract,
  replacementConfirmed = true,
}: {
  contract: Contract
  replacementConfirmed?: boolean
}) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const { canCreateOrSign, profile } = useOrganizationPermissions()
  const consent = getSigningConsent(contract, role)
  const emailVerified = profile.data?.emailVerified === true
  const fresh = useFreshLogin()
  const cache = useQueryClient()
  const verification = useRecoverableWrite("verify-signature", contract.id)
  const [session] = useState(() =>
    role && contract.hash
      ? new SigningSession(contract.id, role, contract.hash)
      : null
  )
  const [accepted, setAccepted] = useState(false)
  const [otp, setOtp] = useState("")
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [expired, setExpired] = useState(false)
  const [now, setNow] = useState(Date.now)
  const lock = useRef(false)
  const [resumed] = useState(
    () =>
      fresh.pendingIntent?.action === "sign" &&
      fresh.pendingIntent.contractId === contract.id
  )
  const replacementPending =
    contract.replacesContractId != null && !replacementConfirmed
  const allowed =
    canCreateOrSign &&
    role !== null &&
    profile.data?.role === role &&
    contract.generation === "coffee" &&
    ["OFFERED", "NEGOTIATING"].includes(contract.status) &&
    !replacementPending &&
    emailVerified &&
    validConsent(consent, contract.id, contract.hash, role)
  async function act(kind: "initiate" | "resend" | "verify") {
    if (lock.current || !allowed || !accepted || !session) return
    lock.current = true
    setBusy(true)
    setError("")
    const intent = { action: "sign", contractId: contract.id, step: kind }
    try {
      fresh.consumeIntent("sign")
      if (!(await fresh.ensureFreshLogin(intent))) return
      if (kind === "verify") {
        const challenge = session.challenge
        if (!userId || !challenge || Date.parse(challenge.expiresAt) <= Date.now()) {
          setExpired(true)
          return
        }
        const queryKey = ["contract", userId, contract.id]
        await verification.run({
          binding: JSON.stringify([challenge.otpId, otp]),
          reconcile: async () => {
            const current = await cache.fetchQuery({
              queryKey,
              queryFn: ({ signal }) => getContract(contract.id, userId, signal),
              retry: false,
              staleTime: 0,
            })
            if (!["OFFERED", "NEGOTIATING"].includes(current.status)) return "changed"
            return current.hash === contract.hash &&
              session.challenge?.otpId === challenge.otpId &&
              Date.parse(challenge.expiresAt) > Date.now()
              ? "replay"
              : "unresolved"
          },
          send: (key) => session.verify(otp, key),
        })
        setOtp("")
        void Promise.allSettled([
          cache.invalidateQueries({
            queryKey: ["contract", userId, contract.id],
          }),
          ...(contract.replacesContractId
            ? [
                cache.invalidateQueries({
                  queryKey: ["contract", userId, contract.replacesContractId],
                }),
              ]
            : []),
          cache.invalidateQueries({ queryKey: ["contracts", userId] }),
        ])
      } else {
        if (verification.pending) return
        setOtp("")
        setExpired(false)
        await session.initiate(consent, kind === "resend")
        setNow(Date.now())
      }
    } catch (failure) {
      setError(
        contract.replacesContractId
          ? replacementConflictError(failure, (c) => SIGNING_PROTOCOL_CODES.has(c))
          : contractError(failure)
      )
      if (await fresh.handleStepUpError(failure, intent)) return
      const { code } = parseApiError(failure)
      if (
        [
          "PRESENTED_CONTENT_HASH_MISMATCH",
          "OTP_TERMS_CHANGED",
          "CONSENT_STATEMENT_OUTDATED",
          "CONTRACT_ALREADY_SIGNED_BY_ACTOR",
        ].includes(code)
      ) {
        setAccepted(false)
        setOtp("")
        await cache.invalidateQueries({
          queryKey: ["contract", userId, contract.id],
        })
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }
  return (
    <section
      className="space-y-4 rounded-md border border-border bg-surface p-4"
      aria-label="Ký hợp đồng"
    >
      <h2 className="text-lg">Ký hợp đồng bằng OTP</h2>
      <Stepper
        steps={["Đọc & đồng ý", "Nhận mã", "Xác nhận"]}
        currentStep={session?.complete ? 3 : session?.challenge ? 2 : 1}
      />
      {resumed && (
        <Banner variant="info">
          Đã quay lại bước ký sau xác thực. Hãy đọc lại điều khoản và xác nhận;
          hệ thống không tự gửi lại thao tác hoặc lưu mã OTP.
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
      {replacementPending && (
        <Banner variant="warning">
          Bản nháp thay thế chưa thể ký vì bên còn lại chưa bấm “Đồng ý thay thế” trên hợp đồng cũ (hoặc đề xuất đã hết hạn).
        </Banner>
      )}
      {contract.hash && (
        <ContentHashDisplay
          className="max-w-full break-all"
          hash={contract.hash}
        />
      )}
      {consent && (
        <>
          <Checkbox
            label={consent.text}
            checked={accepted}
            disabled={!allowed || busy}
            onCheckedChange={setAccepted}
          />
          <p className="text-xs text-text-secondary">
            Phiên bản cam kết: {consent.version}
          </p>
        </>
      )}
      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}
      {verification.pending && !busy && (
        <Banner
          variant="warning"
          role="status"
          actionLabel="Kiểm tra trạng thái hợp đồng"
          onAction={() => void cache.invalidateQueries({
            queryKey: ["contract", userId, contract.id],
          }).catch(() => {})}
        >
          Chưa xác nhận được kết quả ký. Nếu mã hiện tại còn hạn, có thể kiểm tra
          lại với cùng mã trong phiên này. Nếu đã rời phiên hoặc mã hết hạn,
          hãy kiểm tra trạng thái hợp đồng và liên hệ bộ phận hỗ trợ.
        </Banner>
      )}
      {session?.complete ? (
        <Banner variant="success">
          Máy chủ đã xác nhận chữ ký của bạn. Trạng thái của bên còn lại và kích
          hoạt được đọc lại từ hợp đồng.
        </Banner>
      ) : session?.challenge ? (
        <div className="space-y-3">
          <p className="text-sm">
            Mã hết hạn lúc {vietnamTime(session.challenge.expiresAt)}
          </p>
          <Countdown
            key={session.challenge.otpId}
            seconds={Math.max(
              0,
              Math.ceil((Date.parse(session.challenge.expiresAt) - now) / 1000)
            )}
            onExpire={() => setExpired(true)}
          />
          <fieldset
            disabled={busy || expired || !allowed}
            aria-label="Nhập mã OTP"
          >
            <OTPInput
              value={otp}
              onChange={setOtp}
              className="gap-1 [&_input]:min-w-0 [&_input]:flex-1 [&_input]:max-w-10"
            />
          </fieldset>
          {expired && <p role="status">Mã đã hết hạn. Vui lòng gửi mã mới.</p>}
          <Button
            disabled={busy || expired || !allowed || otp.length !== 6}
            onClick={() => void act("verify")}
          >
            Xác nhận chữ ký
          </Button>
          <Button
            variant="outline"
            disabled={busy || verification.pending || !allowed || Date.now() < session.resendAfter}
            onClick={() => void act("resend")}
          >
            Gửi lại mã
          </Button>
          {session.resendAfter > now && (
            <Countdown
              key={`resend-${session.resendAfter}`}
              seconds={Math.ceil((session.resendAfter - now) / 1000)}
              onExpire={() => setNow(Date.now())}
              className="text-sm"
            />
          )}
        </div>
      ) : (
        <Button
          disabled={
            busy ||
            verification.pending ||
            !allowed ||
            !accepted ||
            !session ||
            Date.now() < session.resendAfter
          }
          onClick={() => void act("initiate")}
        >
          {busy ? "Đang xử lý…" : "Gửi mã OTP"}
        </Button>
      )}
      {session && !session.challenge && session.resendAfter > now && (
        <Countdown
          key={`retry-${session.resendAfter}`}
          seconds={Math.max(0, Math.ceil((session.resendAfter - now) / 1000))}
          onExpire={() => setNow(Date.now())}
          className="text-sm"
        />
      )}
    </section>
  )
}
