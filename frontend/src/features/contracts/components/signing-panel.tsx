import { useEffect, useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { useFreshLogin } from "@/features/auth"
import { useActionStatement } from "@/features/consents"
import { useOrganizationPermissions } from "@/features/organization"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { Stepper } from "@/shared/ui/stepper"
import { parseApiError } from "@/shared/api/errors"
import { useRecoverableWrite } from "@/shared/api/operation-recovery"
import { getActionConsent } from "../api/capabilities"
import { getContract } from "../api/contracts"
import { signingResetNotice, validConsent } from "../api/signing"
import { SigningSession } from "../hooks/signing-session"
import {
  contractError,
  participantRole,
} from "../types/presentation"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import type { Contract } from "../types/contract"
import {
  authAgeSeconds,
  JUST_LOGGED_IN_SECONDS,
  loginDeadlineMs,
  maskEmail,
  RESEND_MIN_LEFT_SECONDS,
  SIGN_WINDOW_SECONDS,
} from "./signing-helpers"
import { SigningOtpSection } from "./signing-otp-section"
import { SigningStatusBanners } from "./signing-status-banners"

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
  const statement = useActionStatement(role && `SIGN_CONTRACT_AS_${role}`)
  const consent = getActionConsent("SIGN_CONTRACT", contract, role, statement)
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

  const slots: Array<{
    role: "BUYER" | "SELLER"
    label: string
    id: string
    name?: string
    signedAt?: string
  }> = [
    {
      role: "BUYER",
      label: "Bên mua",
      id: contract.buyerId,
      name: contract.buyerName,
      signedAt: contract.signedBy?.find((item) => item.role === "BUYER")?.signedAt,
    },
    {
      role: "SELLER",
      label: "Bên bán",
      id: contract.sellerId,
      name: contract.sellerName,
      signedAt: contract.signedBy?.find((item) => item.role === "SELLER")?.signedAt,
    },
  ]

  return (
    <section
      className="overflow-hidden rounded-lg border border-border bg-surface"
      aria-label="Ký hợp đồng"
    >
      <div className="flex flex-col gap-3 border-b border-border-soft bg-surface-subtle px-5 py-4 sm:flex-row sm:items-center sm:justify-between">
        <h2 className="text-h2 font-bold text-text-primary">Chữ ký hai bên</h2>
        <Stepper
          steps={["Đọc & đồng ý", "Nhập mã", "Đã ký"]}
          currentStep={signed ? 3 : session?.challenge ? 2 : 1}
          orientation="horizontal"
          className="w-full sm:w-auto sm:min-w-80"
        />
      </div>

      <div className="space-y-5 p-5">
        <div className="grid gap-3 sm:grid-cols-2">
          {slots.map((slot) => {
            const mine = slot.role === role
            // signedBy is undefined while the server does not send it: then the other party's state is unknown.
            const known = contract.signedBy !== undefined || mine
            const slotSigned = Boolean(slot.signedAt) || (mine && signed)
            return (
              <div
                key={slot.role}
                className={
                  mine
                    ? "rounded-md border-2 border-primary/40 bg-primary-tint/40 p-4"
                    : "rounded-md border border-border p-4"
                }
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-caption font-semibold text-text-secondary">
                    {mine ? `${slot.label} (bạn)` : slot.label}
                  </span>
                  {slotSigned ? (
                    <span className="inline-flex items-center gap-1 text-caption font-semibold text-success">
                      <span className="ms text-base" aria-hidden="true">
                        check_circle
                      </span>
                      Đã ký
                    </span>
                  ) : known ? (
                    <span className="inline-flex items-center gap-1 text-caption text-text-muted">
                      <span className="ms text-base" aria-hidden="true">
                        hourglass_top
                      </span>
                      Chưa ký
                    </span>
                  ) : (
                    <span className="text-caption text-text-muted">Chưa rõ</span>
                  )}
                </div>
                <div className="mt-1 truncate text-meta font-semibold text-text-primary">
                  {slot.name ?? `Tổ chức ${slot.id.slice(0, 8)}`}
                </div>
                <div className="mt-4 flex h-10 items-end border-b border-dashed border-border">
                  {slotSigned ? (
                    <span className="text-caption text-text-primary">
                      {slot.signedAt ? vietnamDateTimeShort(slot.signedAt) : "Đã ký"}
                    </span>
                  ) : (
                    <span className="text-caption text-text-muted">
                      {mine ? "Chữ ký của bạn" : known ? "Chờ chữ ký" : "Chưa có thông tin chữ ký"}
                    </span>
                  )}
                </div>
              </div>
            )
          })}
        </div>

        {contract.hash ? (
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-border-soft bg-surface-subtle px-4 py-3">
            <div className="flex items-center gap-2 text-caption text-text-secondary">
              <span className="ms text-base" aria-hidden="true">
                fact_check
              </span>
              Mã vân tay văn bản
            </div>
            <ContentHashDisplay
              className="max-w-full break-all"
              hash={contract.hash}
            />
          </div>
        ) : null}

        <SigningStatusBanners
          role={role}
          resumeSameTerms={resume ? resume.sameTerms : null}
          signed={signed}
          canCreateOrSign={canCreateOrSign}
          emailVerified={emailVerified}
          otherSignedAt={otherSignature?.signedAt}
          statement={statement}
          contentHash={contract.hash}
          consent={consent}
          accepted={accepted}
          allowed={allowed}
          busy={busy}
          error={error}
          verificationPending={verification.pending}
          onAcceptedChange={(next) => {
            setAccepted(next)
            if (next) onAcceptConsent?.()
          }}
          onCheckStatus={() =>
            void cache
              .invalidateQueries({
                queryKey: ["contract", userId, contract.id],
              })
              .catch(() => {})
          }
        />
        <SigningOtpSection
          role={role}
          signed={signed}
          mySignedAt={mySignature?.signedAt}
          hasOtherSignature={Boolean(otherSignature)}
          session={session}
          email={email}
          challengeDeadline={challengeDeadline}
          now={now}
          otp={otp}
          busy={busy}
          expired={expired}
          allowed={allowed}
          accepted={accepted}
          error={error}
          verificationPending={verification.pending}
          onOtpChange={setOtp}
          onExpire={() => setExpired(true)}
          onTick={() => setNow(Date.now())}
          onAct={(kind) => void act(kind)}
        />
      </div>
    </section>
  )
}
