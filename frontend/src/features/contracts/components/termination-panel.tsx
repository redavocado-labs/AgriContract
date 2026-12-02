import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useFreshLogin } from "@/features/auth"
import { useActionConsentStatements } from "@/features/consents"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { Deadline } from "@/shared/ui/deadline"
import { Modal } from "@/shared/ui/modal"
import { OTPInput } from "@/shared/ui/otp-input"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  confirmMutualTermination,
  executeTermination,
  initiateConfirmMutualTermination,
  initiateExecuteTermination,
  proposeMutualTermination,
  type TerminationOtpChallenge,
} from "../api/termination"
import type { Contract, TerminationRight } from "../types/contract"
import {
  breachReasonLabel,
  contractError,
  participantRole,
  vietnamTime,
} from "../types/presentation"

const BLOCKING_STATUSES = new Set([
  "SELLER_WEIGHED",
  "BUYER_RECEIVED",
  "AWAITING_SELLER_RESPONSE",
  "CONTESTED",
  "FORCE_MAJEURE_PENDING_REVIEW",
])

const RESEND_COOLDOWN_MS = 60_000

type PendingModal =
  | { kind: "propose" }
  | { kind: "confirm" }
  | { kind: "breach"; right: TerminationRight }
  | null

function isRightActive(right: TerminationRight) {
  if (!right.expiresAt) return true
  return Date.parse(right.expiresAt) > Date.now()
}

function actionTypeForModal(modal: PendingModal): string | null {
  if (!modal) return null
  if (modal.kind === "propose") return "PROPOSE_MUTUAL_TERMINATION"
  if (modal.kind === "confirm") return "CONFIRM_MUTUAL_TERMINATION"
  return "TERMINATE_FOR_BREACH"
}

export function TerminationPanel({ contract }: { contract: Contract }) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const fresh = useFreshLogin()
  const cache = useQueryClient()
  const toast = useToast()

  const isVisible =
    contract.generation === "coffee" &&
    contract.status === "ACTIVE" &&
    role !== null &&
    !contract.terminalDecision

  const statementsQuery = useActionConsentStatements(undefined, isVisible)

  const [modal, setModal] = useState<PendingModal>(null)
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

  if (!isVisible || !role) {
    return null
  }

  const blockingMilestone = contract.milestones.find(
    (m) =>
      BLOCKING_STATUSES.has(m.status) || m.fundingStatus === "FUNDING_PENDING"
  )
  const proposal = contract.mutualTerminationProposal
  const proposalOpen =
    proposal != null && Date.parse(proposal.expiresAt) > Date.now()
  const usedByRole = contract.mutualTerminationProposalsUsed?.[role] ?? 0
  const maxProposals = 3
  const remainingProposals = Math.max(0, maxProposals - usedByRole)

  const allRights = (contract.terminationRights ?? []).filter(isRightActive)
  const myRights = allRights.filter((item) => item.holderRole === role)
  const counterpartyRights = allRights.filter(
    (item) => item.holderRole !== role
  )

  const currentActionType = actionTypeForModal(modal)
  const activeStatement =
    currentActionType && statementsQuery.data
      ? statementsQuery.data.find(
          (item) =>
            item.actionType === currentActionType && item.role === role
        ) ?? null
      : null

  const validHash = Boolean(
    contract.hash && /^[a-f0-9]{64}$/.test(contract.hash)
  )
  const requiresOtp = modal?.kind === "confirm" || modal?.kind === "breach"

  function openModal(next: Exclude<PendingModal, null>) {
    setError("")
    setAccepted(false)
    setChallenge(null)
    setOtp("")
    setExpired(false)
    setResendAfter(0)
    idempotencyKey.current = null
    setModal(next)
  }

  function closeModal() {
    if (busy) return
    setModal(null)
    setError("")
    setAccepted(false)
    setChallenge(null)
    setOtp("")
    setExpired(false)
    setResendAfter(0)
    idempotencyKey.current = null
  }

  async function refresh() {
    if (!userId) return
    await Promise.allSettled([
      cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
      cache.invalidateQueries({ queryKey: ["contracts", userId] }),
    ])
  }

  function getStableKey(tag: string) {
    if (idempotencyKey.current?.tag !== tag) {
      idempotencyKey.current = { tag, key: newIdempotencyKey() }
    }
    return idempotencyKey.current.key
  }

  async function runPropose() {
    if (!modal || modal.kind !== "propose" || lock.current) return
    if (!accepted || !activeStatement || !validHash || !contract.hash) return
    lock.current = true
    setBusy(true)
    setError("")
    try {
      const key = getStableKey("propose")
      await proposeMutualTermination(
        contract.id,
        {
          consentStatementVersion: activeStatement.statementVersion,
          presentedContentHash: contract.hash,
        },
        key
      )
      toast.add({
        title: "Đã gửi đề nghị chấm dứt hợp đồng theo thoả thuận",
        type: "success",
      })
      idempotencyKey.current = null
      setModal(null)
      setAccepted(false)
      await refresh()
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        idempotencyKey.current = null
      }
      setError(contractError(failure))
      if (status === 409) {
        await refresh()
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  async function runInitiateOtp(isResend: boolean) {
    if (!modal || modal.kind === "propose" || lock.current) return
    if (!accepted || !activeStatement || !validHash || !contract.hash) return
    lock.current = true
    setBusy(true)
    setError("")
    const intent = {
      action:
        modal.kind === "confirm"
          ? "confirm-mutual-termination"
          : "execute-breach-termination",
      contractId: contract.id,
      step: isResend ? "resend" : "initiate",
    }
    try {
      fresh.consumeIntent(intent.action)
      if (!(await fresh.ensureFreshLogin(intent))) return
      const key = isResend
        ? newIdempotencyKey()
        : getStableKey(
            modal.kind === "breach"
              ? `initiate-breach:${modal.right.attributionDecisionId}`
              : "initiate-confirm"
          )
      const nextChallenge =
        modal.kind === "confirm"
          ? await initiateConfirmMutualTermination(
              contract.id,
              {
                consentStatementVersion: activeStatement.statementVersion,
                presentedContentHash: contract.hash,
              },
              key
            )
          : await initiateExecuteTermination(
              contract.id,
              {
                consentStatementVersion: activeStatement.statementVersion,
                presentedContentHash: contract.hash,
                attributionDecisionId: modal.right.attributionDecisionId,
                breachCaseId: modal.right.breachCaseId,
              },
              key
            )
      setChallenge(nextChallenge)
      setOtp("")
      setExpired(false)
      const ts = Date.now()
      setNow(ts)
      setResendAfter(ts + RESEND_COOLDOWN_MS)
      idempotencyKey.current = null
      toast.add({
        title: "Đã gửi mã OTP xác nhận tới email của bạn",
        type: "info",
      })
    } catch (failure) {
      setError(contractError(failure))
      if (await fresh.handleStepUpError(failure, intent)) return
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        idempotencyKey.current = null
      }
      if (status === 409) {
        await refresh()
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  async function runVerifyOtp() {
    if (!modal || modal.kind === "propose" || !challenge || lock.current) return
    if (Date.parse(challenge.expiresAt) <= Date.now()) {
      setExpired(true)
      return
    }
    if (!/^\d{6}$/.test(otp)) {
      setError("Nhập đủ 6 chữ số OTP.")
      return
    }
    lock.current = true
    setBusy(true)
    setError("")
    const intent = {
      action:
        modal.kind === "confirm"
          ? "confirm-mutual-termination"
          : "execute-breach-termination",
      contractId: contract.id,
      step: "verify",
    }
    try {
      fresh.consumeIntent(intent.action)
      if (!(await fresh.ensureFreshLogin(intent))) return
      const key = getStableKey(
        modal.kind === "breach"
          ? `verify-breach:${challenge.otpId}`
          : `verify-confirm:${challenge.otpId}`
      )
      if (modal.kind === "confirm") {
        await confirmMutualTermination(
          contract.id,
          { otpId: challenge.otpId, otpCode: otp },
          key
        )
        toast.add({
          title: "Đã xác nhận chấm dứt hợp đồng theo thoả thuận",
          type: "success",
        })
      } else {
        await executeTermination(
          contract.id,
          {
            terminationType: "TERMINATION_FOR_BREACH",
            attributionDecisionId: modal.right.attributionDecisionId,
            breachCaseId: modal.right.breachCaseId,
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
      idempotencyKey.current = null
      setModal(null)
      setAccepted(false)
      setChallenge(null)
      setOtp("")
      await refresh()
    } catch (failure) {
      setError(contractError(failure))
      if (await fresh.handleStepUpError(failure, intent)) return
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        idempotencyKey.current = null
      }
      if (status === 409) {
        await refresh()
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-h3 font-bold text-text-primary">
            Chấm dứt hợp đồng
          </h2>
          <p className="text-meta text-text-secondary">
            Chấm dứt phần nghĩa vụ còn lại chưa tất toán khi hai bên đồng thuận
            hoặc có quyết định quy lỗi cuối.
          </p>
        </div>
        <StatusBadge variant="neutral">
          {`Lượt đề nghị thoả thuận: ${usedByRole}/${maxProposals}`}
        </StatusBadge>
      </div>

      {blockingMilestone && (
        <Banner variant="warning">
          {`Đợt ${blockingMilestone.milestoneIndex} đang ở giai đoạn giao hàng hoặc chờ khoá tiền. Hợp đồng chỉ chấm dứt được sau khi đợt này hoàn tất.`}
        </Banner>
      )}

      <div className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4">
        <h3 className="text-body-sm font-semibold text-text-primary">
          Chấm dứt theo thoả thuận
        </h3>
        {proposalOpen && proposal.proposedBy === role ? (
          <Banner variant="info">
            {`Bạn đã gửi đề nghị chấm dứt theo thoả thuận lúc ${vietnamTime(proposal.proposedAt)}. Đang chờ bên kia xác nhận trước ${vietnamTime(proposal.expiresAt)} (hết hạn sẽ tự huỷ).`}
          </Banner>
        ) : proposalOpen && proposal.proposedBy !== role ? (
          <div className="space-y-3">
            <Banner variant="warning">
              {`Bên kia đã đề nghị chấm dứt hợp đồng theo thoả thuận lúc ${vietnamTime(proposal.proposedAt)}. Nếu đồng ý, hãy xác nhận bằng mã OTP trước ${vietnamTime(proposal.expiresAt)}. Không xác nhận đúng hạn xem như từ chối.`}
            </Banner>
            <Button
              variant="outline"
              disabled={Boolean(blockingMilestone) || busy}
              onClick={() => openModal({ kind: "confirm" })}
            >
              <span>Xác nhận chấm dứt theo thoả thuận</span>
            </Button>
          </div>
        ) : (
          <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
            <p className="text-meta text-text-secondary">
              {remainingProposals > 0
                ? `Bạn còn ${remainingProposals} lượt đề nghị (hiệu lực 3 ngày làm việc mỗi lượt).`
                : "Bạn đã dùng hết 3 lượt đề nghị chấm dứt theo thoả thuận trên hợp đồng này."}
            </p>
            <Button
              variant="outline"
              disabled={
                Boolean(blockingMilestone) || remainingProposals === 0 || busy
              }
              onClick={() => openModal({ kind: "propose" })}
            >
              <span>Đề nghị chấm dứt theo thoả thuận</span>
            </Button>
          </div>
        )}
      </div>

      {(myRights.length > 0 || counterpartyRights.length > 0) && (
        <div className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4">
          <h3 className="text-body-sm font-semibold text-text-primary">
            Chấm dứt do vi phạm
          </h3>
          {myRights.map((right) => (
            <div
              key={right.attributionDecisionId}
              className="space-y-2.5 rounded-md border border-border bg-surface p-3.5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-body-sm font-semibold text-text-primary">
                  {`Quyền chấm dứt từ vi phạm: ${breachReasonLabel(right.breachReasonCode)}`}
                </span>
                <StatusBadge variant={right.blocked ? "warning" : "danger"}>
                  {right.blocked
                    ? "Đang bị tạm chặn"
                    : right.expiresAt
                      ? `Hạn ${vietnamTime(right.expiresAt)}`
                      : "Chờ đợt dở xong để tính hạn"}
                </StatusBadge>
              </div>
              {right.blocked ? (
                <Banner variant="warning">
                  Bạn cũng đang có lỗi chưa xử lý hoặc đang trong thời hạn khắc
                  phục nộp tiền nên tạm thời không dùng được quyền chấm dứt do
                  lỗi bên kia.
                </Banner>
              ) : (
                <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
                  <p className="text-caption text-text-secondary">
                    Quyết định quy lỗi đã chốt cuối. Sau khi xác nhận OTP, toàn
                    bộ cọc của bên vi phạm được chuyển cho bạn.
                  </p>
                  <Button
                    variant="destructive-solid"
                    disabled={Boolean(blockingMilestone) || busy}
                    onClick={() => openModal({ kind: "breach", right })}
                  >
                    <span>Chấm dứt do vi phạm</span>
                  </Button>
                </div>
              )}
            </div>
          ))}
          {counterpartyRights.map((right) => (
            <Banner key={right.attributionDecisionId} variant="info">
              {`Bên kia đang có quyền chấm dứt hợp đồng do vi phạm (${breachReasonLabel(right.breachReasonCode)})${
                right.expiresAt
                  ? ` trước ${vietnamTime(right.expiresAt)}.`
                  : " (chờ đợt giao dở xong để tính hạn 3 ngày làm việc)."
              }`}
            </Banner>
          ))}
        </div>
      )}

      <Modal
        open={modal !== null}
        onOpenChange={(open) => !open && closeModal()}
        title={
          modal?.kind === "propose"
            ? "Đề nghị chấm dứt hợp đồng theo thoả thuận?"
            : modal?.kind === "confirm"
              ? "Xác nhận chấm dứt hợp đồng theo thoả thuận"
              : "Chấm dứt hợp đồng do vi phạm"
        }
        titleClassName={modal?.kind === "breach" ? "text-danger" : undefined}
        footer={
          modal?.kind === "propose" ? (
            <>
              <Button variant="outline" disabled={busy} onClick={closeModal}>
                <span>Đóng</span>
              </Button>
              <Button
                disabled={
                  busy || !accepted || !activeStatement || !validHash
                }
                onClick={() => void runPropose()}
              >
                <span>{busy ? "Đang gửi…" : "Gửi đề nghị"}</span>
              </Button>
            </>
          ) : !challenge ? (
            <>
              <Button variant="outline" disabled={busy} onClick={closeModal}>
                <span>Đóng</span>
              </Button>
              <Button
                variant={
                  modal?.kind === "breach" ? "destructive-solid" : "default"
                }
                disabled={
                  busy || !accepted || !activeStatement || !validHash
                }
                onClick={() => void runInitiateOtp(false)}
              >
                <span>
                  {busy ? "Đang gửi mã…" : "Gửi mã OTP xác nhận"}
                </span>
              </Button>
            </>
          ) : (
            <>
              <Button variant="outline" disabled={busy} onClick={closeModal}>
                <span>Đóng</span>
              </Button>
              <Button
                variant={
                  modal?.kind === "breach" ? "destructive-solid" : "default"
                }
                disabled={busy || expired || otp.length !== 6}
                onClick={() => void runVerifyOtp()}
              >
                <span>
                  {busy
                    ? "Đang xác nhận…"
                    : modal?.kind === "confirm"
                      ? "Xác nhận chấm dứt"
                      : "Thực hiện chấm dứt"}
                </span>
              </Button>
            </>
          )
        }
      >
        <div className="space-y-4">
          {modal?.kind === "breach" ? (
            <>
              <p className="text-meta text-text-secondary">
                Căn cứ quyết định cuối:{" "}
                <strong className="text-text-primary">
                  {breachReasonLabel(modal.right.breachReasonCode)}
                </strong>
                .
              </p>
              <ul className="list-disc space-y-1 pl-5 text-meta text-text-secondary">
                <li>
                  Bên vi phạm mất toàn bộ tiền cọc đã khoá cho bên bị hại; cọc
                  của bên bị hại được hoàn về chủ.
                </li>
                <li>
                  Tiền các đợt đã khoá nhưng chưa cân giao hàng luôn hoàn về bên
                  mua.
                </li>
                <li>
                  Phạt vi phạm tính theo tỷ lệ phạt trên các đợt bị bỏ (tối đa
                  8 %), trừ phần cọc đã mất; phần vượt quá (nếu có) là khoản phạt
                  chưa thu được chỉ dùng làm bằng chứng trọng tài/toà án.
                </li>
                <li>
                  Bên vi phạm bị khoá uy tín theo quy định; hợp đồng khoá mọi
                  thao tác giao nhận cho tới khi tiền về hết.
                </li>
              </ul>
            </>
          ) : (
            <ul className="list-disc space-y-1 pl-5 text-meta text-text-secondary">
              <li>
                Hai bên dừng toàn bộ các đợt chưa tất toán, không bên nào bị
                phạt vi phạm và không bị khoá uy tín.
              </li>
              <li>
                Tiền cọc của hai bên được hoàn trả về đúng chủ sở hữu.
              </li>
              <li>
                Tiền các đợt đã khoá nhưng chưa cân hàng được hoàn trả về bên
                mua.
              </li>
              {modal?.kind === "propose" && (
                <li>
                  Đề nghị có hiệu lực 3 ngày làm việc và tính vào 1 trong tối đa
                  3 lượt đề nghị của bạn.
                </li>
              )}
            </ul>
          )}

          {contract.hash ? (
            <div className="space-y-1.5 rounded-md border border-border-soft bg-surface-subtle p-3">
              <p className="text-caption font-medium text-text-secondary">
                Mã vân tay điều khoản hợp đồng (SHA-256)
              </p>
              <ContentHashDisplay
                className="max-w-full break-all"
                hash={contract.hash}
              />
            </div>
          ) : (
            <Banner variant="warning">
              Chưa có mã vân tay điều khoản hợp lệ để ghi nhận cam kết. Vui lòng
              tải lại hợp đồng.
            </Banner>
          )}

          {statementsQuery.isPending ? (
            <p className="text-meta text-text-secondary" role="status">
              Đang tải văn bản cam kết…
            </p>
          ) : activeStatement ? (
            <div className="space-y-1.5">
              <Checkbox
                checked={accepted}
                disabled={busy || Boolean(challenge)}
                onCheckedChange={(checked) => setAccepted(Boolean(checked))}
                label={activeStatement.text}
              />
              <p className="text-caption text-text-muted">
                {`Phiên bản cam kết: ${activeStatement.statementVersion}`}
              </p>
            </div>
          ) : (
            <Banner variant="warning">
              Không tải được văn bản cam kết cho thao tác này. Vui lòng thử tải
              lại.
            </Banner>
          )}

          {requiresOtp && challenge ? (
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
                  onExpire={() => setExpired(true)}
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
                  onChange={setOtp}
                  className="gap-1 [&_input]:min-w-0 [&_input]:flex-1 [&_input]:max-w-10"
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
                  onClick={() => void runInitiateOtp(true)}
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
                      onExpire={() => setNow(Date.now())}
                      className="text-caption"
                    />
                  </span>
                ) : null}
              </div>
            </div>
          ) : null}

          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
        </div>
      </Modal>
    </section>
  )
}
