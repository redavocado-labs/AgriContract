import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { Modal } from "@/shared/ui/modal"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  confirmMutualTermination,
  executeTermination,
  proposeMutualTermination,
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

type PendingModal =
  | { kind: "propose" }
  | { kind: "confirm" }
  | { kind: "breach"; right: TerminationRight }
  | null

function isRightActive(right: TerminationRight) {
  if (!right.expiresAt) return true
  return Date.parse(right.expiresAt) > Date.now()
}

export function TerminationPanel({ contract }: { contract: Contract }) {
  const { userId, roles } = useAuthStore()
  const role = participantRole(contract, userId ?? "", roles)
  const cache = useQueryClient()
  const toast = useToast()

  const [modal, setModal] = useState<PendingModal>(null)
  const [ackBreachConsequence, setAckBreachConsequence] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const lock = useRef(false)
  const idempotencyKey = useRef<{ tag: string; key: string } | null>(null)

  if (
    contract.generation !== "coffee" ||
    contract.status !== "ACTIVE" ||
    !role ||
    contract.terminalDecision
  ) {
    return null
  }

  const blockingMilestone = contract.milestones.find(
    (m) =>
      BLOCKING_STATUSES.has(m.status) || m.fundingStatus === "FUNDING_PENDING"
  )
  const proposal = contract.mutualTerminationProposal
  const proposalOpen = proposal != null && Date.parse(proposal.expiresAt) > Date.now()
  const usedByRole = contract.mutualTerminationProposalsUsed?.[role] ?? 0
  const maxProposals = 3
  const remainingProposals = Math.max(0, maxProposals - usedByRole)

  const allRights = (contract.terminationRights ?? []).filter(isRightActive)
  const myRights = allRights.filter((item) => item.holderRole === role)
  const counterpartyRights = allRights.filter((item) => item.holderRole !== role)

  async function refresh() {
    if (!userId) return
    await Promise.allSettled([
      cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
      cache.invalidateQueries({ queryKey: ["contracts", userId] }),
    ])
  }

  async function runAction() {
    if (!modal || lock.current) return
    if (modal.kind === "breach" && !ackBreachConsequence) return
    lock.current = true
    const tag =
      modal.kind === "breach"
        ? `breach:${modal.right.attributionDecisionId}`
        : modal.kind
    if (idempotencyKey.current?.tag !== tag) {
      idempotencyKey.current = { tag, key: newIdempotencyKey() }
    }
    setBusy(true)
    setError("")
    try {
      const key = idempotencyKey.current.key
      if (modal.kind === "propose") {
        await proposeMutualTermination(contract.id, key)
        toast.add({
          title: "Đã gửi đề nghị chấm dứt hợp đồng theo thoả thuận",
          type: "success",
        })
      } else if (modal.kind === "confirm") {
        await confirmMutualTermination(contract.id, key)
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
      setAckBreachConsequence(false)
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

  function closeModal() {
    if (busy) return
    setModal(null)
    setError("")
    setAckBreachConsequence(false)
  }

  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-lg">Chấm dứt hợp đồng</h2>
          <p className="text-sm text-text-secondary">
            Chấm dứt phần nghĩa vụ còn lại chưa tất toán khi hai bên đồng thuận hoặc có quyết định quy lỗi cuối.
          </p>
        </div>
        <StatusBadge variant="neutral">
          Lượt đề nghị thoả thuận: {usedByRole}/{maxProposals}
        </StatusBadge>
      </div>

      {blockingMilestone && (
        <Banner variant="warning">
          Đợt {blockingMilestone.milestoneIndex} đang ở giai đoạn giao hàng hoặc chờ khoá tiền. Hợp đồng chỉ chấm dứt được sau khi đợt này hoàn tất.
        </Banner>
      )}

      <div className="space-y-3 rounded-sm border border-border bg-page-bg p-3.5">
        <h3 className="text-sm font-medium text-text-primary">
          Chấm dứt theo thoả thuận
        </h3>
        {proposalOpen && proposal.proposedBy === role ? (
          <Banner variant="info">
            Bạn đã gửi đề nghị chấm dứt theo thoả thuận lúc{" "}
            {vietnamTime(proposal.proposedAt)}. Đang chờ bên kia xác nhận trước{" "}
            {vietnamTime(proposal.expiresAt)} (hết hạn sẽ tự huỷ).
          </Banner>
        ) : proposalOpen && proposal.proposedBy !== role ? (
          <div className="space-y-3">
            <Banner variant="warning">
              Bên kia đã đề nghị chấm dứt hợp đồng theo thoả thuận lúc{" "}
              {vietnamTime(proposal.proposedAt)}. Nếu đồng ý, hãy xác nhận trước{" "}
              {vietnamTime(proposal.expiresAt)}. Không xác nhận đúng hạn xem như từ chối.
            </Banner>
            <Button
              variant="outline"
              disabled={Boolean(blockingMilestone) || busy}
              onClick={() => {
                setError("")
                setModal({ kind: "confirm" })
              }}
            >
              Xác nhận chấm dứt theo thoả thuận
            </Button>
          </div>
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm text-text-secondary">
              {remainingProposals > 0
                ? `Bạn còn ${remainingProposals} lượt đề nghị (hiệu lực 3 ngày làm việc mỗi lượt).`
                : "Bạn đã dùng hết 3 lượt đề nghị chấm dứt theo thoả thuận trên hợp đồng này."}
            </p>
            <Button
              variant="outline"
              disabled={
                Boolean(blockingMilestone) || remainingProposals === 0 || busy
              }
              onClick={() => {
                setError("")
                setModal({ kind: "propose" })
              }}
            >
              Đề nghị chấm dứt theo thoả thuận
            </Button>
          </div>
        )}
      </div>

      {(myRights.length > 0 || counterpartyRights.length > 0) && (
        <div className="space-y-3 rounded-sm border border-border bg-page-bg p-3.5">
          <h3 className="text-sm font-medium text-text-primary">
            Chấm dứt do vi phạm
          </h3>
          {myRights.map((right) => (
            <div
              key={right.attributionDecisionId}
              className="space-y-2.5 rounded-sm border border-border bg-surface p-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-sm font-medium text-text-primary">
                  Quyền chấm dứt từ vi phạm:{" "}
                  {breachReasonLabel(right.breachReasonCode)}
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
                  Bạn cũng đang có lỗi chưa xử lý hoặc đang trong thời hạn khắc phục nộp tiền nên tạm thời không dùng được quyền chấm dứt do lỗi bên kia.
                </Banner>
              ) : (
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <p className="text-xs text-text-secondary">
                    Quyết định quy lỗi đã chốt cuối. Sau khi bấm chấm dứt, toàn bộ cọc của bên vi phạm được chuyển cho bạn.
                  </p>
                  <Button
                    variant="destructive-solid"
                    disabled={Boolean(blockingMilestone) || busy}
                    onClick={() => {
                      setError("")
                      setAckBreachConsequence(false)
                      setModal({ kind: "breach", right })
                    }}
                  >
                    Chấm dứt do vi phạm
                  </Button>
                </div>
              )}
            </div>
          ))}
          {counterpartyRights.map((right) => (
            <Banner key={right.attributionDecisionId} variant="info">
              Bên kia đang có quyền chấm dứt hợp đồng do vi phạm (
              {breachReasonLabel(right.breachReasonCode)})
              {right.expiresAt
                ? ` trước ${vietnamTime(right.expiresAt)}.`
                : " (chờ đợt giao dở xong để tính hạn 3 ngày làm việc)."}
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
              ? "Xác nhận chấm dứt hợp đồng theo thoả thuận?"
              : "Chấm dứt hợp đồng do vi phạm?"
        }
        titleClassName={modal?.kind === "breach" ? "text-danger" : undefined}
        footer={
          <>
            <Button variant="outline" disabled={busy} onClick={closeModal}>
              Đóng
            </Button>
            <Button
              variant={modal?.kind === "breach" ? "destructive-solid" : "default"}
              disabled={
                busy || (modal?.kind === "breach" && !ackBreachConsequence)
              }
              onClick={() => void runAction()}
            >
              {busy
                ? "Đang gửi…"
                : modal?.kind === "propose"
                  ? "Gửi đề nghị"
                  : modal?.kind === "confirm"
                    ? "Xác nhận chấm dứt"
                    : "Thực hiện chấm dứt"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          {modal?.kind === "breach" ? (
            <>
              <p>
                Căn cứ quyết định cuối:{" "}
                <strong className="text-text-primary">
                  {breachReasonLabel(modal.right.breachReasonCode)}
                </strong>
                .
              </p>
              <ul className="list-disc space-y-1 pl-5">
                <li>
                  Bên vi phạm mất toàn bộ tiền cọc đã khoá cho bên bị hại; cọc của bên bị hại được hoàn về chủ.
                </li>
                <li>
                  Tiền các đợt đã khoá nhưng chưa cân giao hàng luôn hoàn về bên mua.
                </li>
                <li>
                  Phạt vi phạm tính theo tỷ lệ phạt trên các đợt bị bỏ (tối đa 8%), trừ phần cọc đã mất; phần vượt quá (nếu có) là khoản phạt chưa thu được chỉ dùng làm bằng chứng trọng tài/toà án.
                </li>
                <li>
                  Bên vi phạm bị khoá uy tín theo quy định; hợp đồng khoá mọi thao tác giao nhận cho tới khi tiền về hết.
                </li>
              </ul>
              <Checkbox
                checked={ackBreachConsequence}
                disabled={busy}
                onCheckedChange={(checked) =>
                  setAckBreachConsequence(Boolean(checked))
                }
                label="Tôi hiểu hậu quả tiền và muốn chấm dứt hợp đồng do vi phạm."
              />
            </>
          ) : (
            <ul className="list-disc space-y-1 pl-5">
              <li>
                Hai bên dừng toàn bộ các đợt chưa tất toán, không bên nào bị phạt vi phạm và không bị khoá uy tín.
              </li>
              <li>
                Tiền cọc của hai bên được hoàn trả về đúng chủ sở hữu.
              </li>
              <li>
                Tiền các đợt đã khoá nhưng chưa cân hàng được hoàn trả về bên mua.
              </li>
              {modal?.kind === "propose" && (
                <li>
                  Đề nghị có hiệu lực 3 ngày làm việc và tính vào 1 trong tối đa 3 lượt đề nghị của bạn.
                </li>
              )}
            </ul>
          )}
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
