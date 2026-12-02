import { useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useActionConsentStatements } from "@/features/consents"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Contract, TerminationRight } from "../types/contract"
import {
  breachReasonLabel,
  participantRole,
  vietnamTime,
} from "../types/presentation"
import {
  TerminationOtpModal,
  type TerminationOtpModalTarget,
} from "./termination-otp-modal"
import { TerminationProposeModal } from "./termination-propose-modal"

const BLOCKING_STATUSES = new Set([
  "SELLER_WEIGHED",
  "BUYER_RECEIVED",
  "AWAITING_SELLER_RESPONSE",
  "CONTESTED",
  "FORCE_MAJEURE_PENDING_REVIEW",
])

type PendingModal =
  | { kind: "propose" }
  | TerminationOtpModalTarget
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
  const cache = useQueryClient()

  const isVisible =
    contract.generation === "coffee" &&
    contract.status === "ACTIVE" &&
    role !== null &&
    !contract.terminalDecision

  const statementsQuery = useActionConsentStatements(undefined, isVisible)
  const [modal, setModal] = useState<PendingModal>(null)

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

  async function refresh() {
    if (!userId) return
    await Promise.allSettled([
      cache.invalidateQueries({ queryKey: ["contract", userId, contract.id] }),
      cache.invalidateQueries({ queryKey: ["contracts", userId] }),
    ])
  }

  const otpTarget: TerminationOtpModalTarget | null =
    modal && modal.kind !== "propose" ? modal : null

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
              disabled={Boolean(blockingMilestone)}
              onClick={() => setModal({ kind: "confirm" })}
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
              disabled={Boolean(blockingMilestone) || remainingProposals === 0}
              onClick={() => setModal({ kind: "propose" })}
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
                    disabled={Boolean(blockingMilestone)}
                    onClick={() => setModal({ kind: "breach", right })}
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

      <TerminationProposeModal
        open={modal?.kind === "propose"}
        contractId={contract.id}
        contractHash={contract.hash}
        validHash={validHash}
        statementsPending={statementsQuery.isPending}
        statement={modal?.kind === "propose" ? activeStatement : null}
        onClose={() => setModal(null)}
        onRefresh={refresh}
      />

      <TerminationOtpModal
        target={otpTarget}
        contractId={contract.id}
        contractHash={contract.hash}
        validHash={validHash}
        statementsPending={statementsQuery.isPending}
        statement={otpTarget ? activeStatement : null}
        onClose={() => setModal(null)}
        onRefresh={refresh}
      />
    </section>
  )
}
