import { useEffect, useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { keycloak } from "@/shared/auth/keycloak"
import { useFreshLogin } from "@/features/auth"
import { useOrganizationPermissions } from "@/features/organization"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { OTPInput } from "@/shared/ui/otp-input"
import { Deadline } from "@/shared/ui/deadline"
import { Stepper } from "@/shared/ui/stepper"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { parseApiError } from "@/shared/api/errors"
import { useRecoverableWrite } from "@/shared/api/operation-recovery"
import { getSigningConsent } from "../api/capabilities"
import { getContract } from "../api/contracts"
import { signingResetNotice, validConsent } from "../api/signing"
import { SigningSession } from "../hooks/signing-session"
import {
  contractError,
  participantRole,
  vietnamTime,
} from "../types/presentation"
import type { Contract } from "../types/contract"

/** signatureAuthMaxAgeSeconds (signature design §4): the signature must come within this long of the step-up login. */
const SIGN_WINDOW_SECONDS = 300
/** "Ký hợp đồng" always asks for the password again, unless the user has just come back from that login. */
const JUST_LOGGED_IN_SECONDS = 30
/** "Gửi lại mã" reuses the login while at least this long is left to type the new code. */
const RESEND_MIN_LEFT_SECONDS = 120
const SAFETY_MS = 5_000

/** Seconds since the last real login, on the server clock; null when the token carries no auth_time. */
function authAgeSeconds(): number | null {
  const { authTime } = useAuthStore.getState()
  if (!authTime || !Number.isFinite(authTime)) return null
  return Date.now() / 1000 - (keycloak.timeSkew ?? 0) - authTime
}

/** When the server stops accepting this login for the signature, in local ms. */
function loginDeadlineMs(): number | null {
  const { authTime } = useAuthStore.getState()
  if (!authTime || !Number.isFinite(authTime)) return null
  return (authTime + SIGN_WINDOW_SECONDS + (keycloak.timeSkew ?? 0)) * 1000 - SAFETY_MS
}

function maskEmail(email: string | null | undefined) {
  if (!email) return null
  const [name, domain] = email.split("@")
  if (!name || !domain) return null
  return `${name.slice(0, 1)}***@${domain}`
}

const OTHER_PARTY = { BUYER: "bên bán", SELLER: "bên mua" } as const

export function SigningPanel({
  contract,
  onTermsChanged,
  onAcceptConsent,
}: {
  contract: Contract
  onTermsChanged?: (message: string) => void
  onAcceptConsent?: () => void
}) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const { canCreateOrSign, profile } = useOrganizationPermissions()
  const consent = getSigningConsent(contract, role)
  const emailVerified = profile.data?.emailVerified === true
  const email = maskEmail(profile.data?.email)
  const fresh = useFreshLogin(SIGN_WINDOW_SECONDS)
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
  // Back from the step-up login started by "Ký hợp đồng" / "Gửi lại mã": continue by itself, but only on the
  // terms the user agreed to before leaving.
  const [resume] = useState(() => {
    const intent = fresh.pendingIntent
    if (
      intent?.action !== "sign" ||
      intent.contractId !== contract.id ||
      (intent.step !== "initiate" && intent.step !== "resend")
    )
      return null
    return {
      step: intent.step as "initiate" | "resend",
      sameTerms: intent.contentHash === contract.hash,
    }
  })
  const resumeStarted = useRef(false)
  const mySignature = role
    ? contract.signedBy?.find((item) => item.role === role)
    : undefined
  const otherSignature = role
    ? contract.signedBy?.find((item) => item.role !== role)
    : undefined
  const signed = session?.complete || !!mySignature
  const allowed =
    canCreateOrSign &&
    role !== null &&
    profile.data?.role === role &&
    contract.generation === "coffee" &&
    ["OFFERED", "NEGOTIATING"].includes(contract.status) &&
    emailVerified &&
    validConsent(consent, contract.id, contract.hash, role)

  // The code is usable until the earlier of its own expiry and the end of the login window: the server refuses a
  // signature more than SIGN_WINDOW_SECONDS after the step-up, even with a valid code.
  const challengeDeadline = session?.challenge
    ? Math.min(
        Date.parse(session.challenge.expiresAt),
        loginDeadlineMs() ?? Number.POSITIVE_INFINITY
      )
    : 0

  async function act(
    kind: "initiate" | "resend" | "verify",
    /** continuing after the step-up login: consent was given before leaving */
    resumed = false
  ) {
    if (lock.current || !allowed || !session) return
    if (!accepted && !resumed) return
    lock.current = true
    setBusy(true)
    setError("")
    const intent = {
      action: "sign",
      contractId: contract.id,
      step: kind,
      contentHash: contract.hash ?? undefined,
    }
    try {
      fresh.consumeIntent("sign")
      if (kind === "verify") {
        const challenge = session.challenge
        if (!userId || !challenge || challengeDeadline <= Date.now()) {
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
          cache.invalidateQueries({ queryKey: ["contracts", userId] }),
        ])
        return
      }
      if (verification.pending) return
      // Design §4: the step-up happens when the user presses "Ký". Right after that login (or when resending
      // with enough of the window left) the code is sent without asking again.
      const age = authAgeSeconds()
      const limit =
        kind === "initiate" && !resumed
          ? JUST_LOGGED_IN_SECONDS
          : SIGN_WINDOW_SECONDS - RESEND_MIN_LEFT_SECONDS
      if (age === null || age > limit) {
        await fresh.ensureFreshLogin(intent, true)
        return
      }
      setOtp("")
      setExpired(false)
      await session.initiate(consent, kind === "resend")
      setNow(Date.now())
    } catch (failure) {
      const parsed = parseApiError(failure)
      if (parsed.status === 403 && parsed.code === "STEP_UP_REQUIRED") {
        if (kind === "verify") {
          // Never leave the page with a code on screen: the user asks for a new one, which logs in again.
          setExpired(true)
          setError(
            "Đã quá 5 phút kể từ lúc bạn đăng nhập lại nên mã này không còn dùng được. Bấm “Gửi lại mã” để nhận mã mới."
          )
          return
        }
        await fresh.ensureFreshLogin(intent, true)
        return
      }
      setError(contractError(failure))
      const notice = signingResetNotice(parsed.code)
      if (notice) {
        onTermsChanged?.(notice)
        setAccepted(false)
        setOtp("")
        await cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] })
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  useEffect(() => {
    if (!resume || resumeStarted.current || !allowed || !session) return
    resumeStarted.current = true
    if (!resume.sameTerms) {
      fresh.consumeIntent("sign")
      return
    }
    setAccepted(true)
    void act(resume.step, true)
    // act reads the current render; run once when the panel can sign
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [allowed, session])

  return (
    <section
      className="space-y-4 rounded-md border border-border bg-surface p-4"
      aria-label="Ký hợp đồng"
    >
      <h2 className="text-lg">Ký hợp đồng bằng OTP</h2>
      <Stepper
        steps={["Đọc & đồng ý", "Nhập mã", "Đã ký"]}
        currentStep={signed ? 3 : session?.challenge ? 2 : 1}
      />
      {resume && !resume.sameTerms && !signed && (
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
      {!signed && otherSignature && role && (
        <Banner variant="info">
          {role === "BUYER" ? "Bên bán" : "Bên mua"} đã ký lúc{" "}
          {vietnamTime(otherSignature.signedAt)}. Hợp đồng đang chờ bạn ký.
        </Banner>
      )}
      {consent && !signed && (
        <div className="space-y-2">
          <Checkbox
            label={consent.text}
            checked={accepted}
            disabled={!allowed || busy}
            onCheckedChange={(next) => {
              setAccepted(next)
              if (next) onAcceptConsent?.()
            }}
          />
          <p className="text-xs text-text-secondary">
            Phiên bản cam kết: {consent.version}
          </p>
        </div>
      )}
      {contract.hash && (
        <div className="space-y-1.5 rounded-md border border-border-soft bg-surface-subtle p-3">
          <p className="text-caption font-medium text-text-secondary">
            Mã vân tay nội dung hợp đồng (SHA-256)
          </p>
          <ContentHashDisplay
            className="max-w-full break-all"
            hash={contract.hash}
          />
        </div>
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
      {signed ? (
        <Banner variant="success">
          {mySignature
            ? `Bạn đã ký lúc ${vietnamTime(mySignature.signedAt)}.`
            : "Bạn đã ký hợp đồng này."}{" "}
          {otherSignature || !role
            ? "Hợp đồng đã đủ hai chữ ký và chờ khoá cọc để kích hoạt."
            : `Đang chờ ${OTHER_PARTY[role]} ký; khi đủ hai chữ ký, hợp đồng chờ khoá cọc để kích hoạt.`}
        </Banner>
      ) : session?.challenge ? (
        <div className="space-y-3">
          <p className="text-sm">
            {email ? `Đã gửi mã tới ${email}. ` : "Đã gửi mã tới email của bạn. "}
            Mã dùng được tới {vietnamTime(new Date(challengeDeadline).toISOString())}
          </p>
          <Deadline
            format="inline"
            key={session.challenge.otpId}
            seconds={Math.max(0, Math.ceil((challengeDeadline - now) / 1000))}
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
          {expired && !error && (
            <p role="status">Mã đã hết hạn. Bấm “Gửi lại mã” để nhận mã mới.</p>
          )}
          <div className="flex flex-wrap items-center gap-3 pt-1">
            <Button
              disabled={busy || expired || !allowed || otp.length !== 6}
              onClick={() => void act("verify")}
            >
              <span>Xác nhận ký</span>
            </Button>
            <Button
              variant="outline"
              disabled={busy || verification.pending || !allowed || Date.now() < session.resendAfter}
              onClick={() => void act("resend")}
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
                  onExpire={() => setNow(Date.now())}
                  className="text-caption"
                />
              </span>
            )}
          </div>
        </div>
      ) : (
        <div className="space-y-2">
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
            {busy ? "Đang xử lý…" : "Ký hợp đồng"}
          </Button>
          <p className="text-caption text-text-secondary">
            {allowed && !accepted
              ? "Tích vào ô xác nhận ở trên để ký hợp đồng."
              : "Bấm “Ký hợp đồng”: bạn đăng nhập lại để xác nhận đúng là bạn, sau đó mã OTP được gửi tới email để hoàn tất chữ ký."}
          </p>
        </div>
      )}
      {session && !session.challenge && !signed && session.resendAfter > now && (
        <Deadline
          format="inline"
          key={`retry-${session.resendAfter}`}
          seconds={Math.max(0, Math.ceil((session.resendAfter - now) / 1000))}
          onExpire={() => setNow(Date.now())}
          className="text-sm"
        />
      )}
    </section>
  )
}
