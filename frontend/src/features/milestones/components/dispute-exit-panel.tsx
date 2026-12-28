import { useState } from "react"
import {
  endSettlementProposal,
  type DisputeExitIntent,
  type MilestoneDetail,
} from "../api/milestones"
import { useMilestoneCommand } from "../hooks/use-milestone"
import { DisputeOtp } from "./dispute-exit-otp"
import { Panel } from "./milestone-parts"
import { useActionStatement } from "@/features/consents"
import type { ParticipantRole } from "@/features/contracts"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"

const roleLabel = { BUYER: "Bên mua", SELLER: "Bên bán" }

export function DisputeExitPanel({
  detail,
  hash,
  role,
}: {
  detail: MilestoneDetail
  hash: string | null
  role: ParticipantRole
}) {
  const exit = detail.disputeExit
  const [choice, setChoice] = useState<DisputeExitIntent["kind"]>()
  const [amount, setAmount] = useState("")
  const request = useMilestoneCommand(detail, "dispute-exit")
  const toast = useToast()
  const refund =
    role === "SELLER"
      ? exit?.buyerPositionRefundAmount
      : exit?.sellerPositionRefundAmount
  const sellerAmount =
    role === "SELLER" ? exit?.buyerPositionAmount : exit?.sellerPositionAmount
  const parsedAmount = /^(?:0|[1-9]\d{0,15})$/.test(amount)
    ? `${amount}.00`
    : null
  const settlementAmount =
    exit?.openProposal?.agreedSellerEntitlementAmount ?? parsedAmount
  const statement = useActionStatement(
    choice === "concede"
      ? `CONCEDE_DISPUTE_AS_${role}`
      : choice === "settlement"
        ? `SETTLE_DISPUTE_AS_${role}`
        : null,
    choice === "concede"
      ? sellerAmount && refund
        ? { X: formatDecimalVnd(sellerAmount), Y: formatDecimalVnd(refund) }
        : {}
      : settlementAmount
        ? { X: formatDecimalVnd(settlementAmount) }
        : {}
  )
  if (!exit?.concedeAllowed && !exit?.settlementAllowed) return null

  const proposal = exit.openProposal
  const proposedHere = proposal?.proposedByRole === role
  const intent: DisputeExitIntent | undefined =
    choice === "concede" && exit.concedeAllowed && refund
      ? { kind: "concede" }
      : choice === "settlement" &&
          exit.settlementAllowed &&
          !proposedHere &&
          settlementAmount
        ? { kind: "settlement", amount: settlementAmount }
        : undefined

  async function endProposal() {
    if (!proposal) return
    const ok = await request.run(`end-${proposal.proposedAt}`, (key) =>
      endSettlementProposal(detail, key)
    )
    if (ok) {
      setChoice(undefined)
      setAmount("")
      toast.add({
        title: proposedHere ? "Đã rút đề xuất" : "Đã từ chối đề xuất",
        type: "success",
      })
    }
  }

  return (
    <Panel
      title="Kết thúc tranh chấp"
      description="Bạn có thể nhận vị thế của bên kia hoặc thỏa thuận số tiền bên bán nhận."
    >
      <KeyValueList
        variant="plain"
        items={[
          {
            label: "Tiền bên bán nhận theo vị thế bên mua",
            stackOnNarrow: true,
            value: <MoneyDisplay amount={exit.buyerPositionAmount} />,
          },
          {
            label: "Tiền bên bán nhận theo vị thế bên bán",
            stackOnNarrow: true,
            value: <MoneyDisplay amount={exit.sellerPositionAmount} />,
          },
        ]}
      />
      {proposal && (
        <div className="space-y-2 rounded-md bg-surface-subtle p-4">
          <h3 className="text-sm font-medium">
            Đề xuất của {roleLabel[proposal.proposedByRole].toLowerCase()}
          </h3>
          <KeyValueList
            variant="plain"
            items={[
              {
                label: "Bên bán nhận",
                stackOnNarrow: true,
                value: (
                  <MoneyDisplay
                    amount={proposal.agreedSellerEntitlementAmount}
                  />
                ),
              },
              ...(proposal.agreedBuyerRefundAmount
                ? [
                    {
                      label: "Bên mua được hoàn",
                      stackOnNarrow: true,
                      value: (
                        <MoneyDisplay
                          amount={proposal.agreedBuyerRefundAmount}
                        />
                      ),
                    },
                  ]
                : []),
              {
                label: "Đề xuất lúc",
                stackOnNarrow: true,
                value: vietnamTime(proposal.proposedAt),
              },
            ]}
          />
          <Button
            variant="outline"
            disabled={request.busy}
            onClick={() => void endProposal()}
          >
            {proposedHere ? "Rút đề xuất" : "Từ chối đề xuất"}
          </Button>
        </div>
      )}
      {request.error && (
        <Banner role="alert" variant="danger">
          {request.error}
        </Banner>
      )}
      {exit.concedeAllowed && !refund && (
        <Banner variant="info">
          Chưa tính được số tiền hoàn nên chưa thể xác nhận nhận lỗi.
        </Banner>
      )}
      {!hash && (
        <Banner variant="info">
          Chưa có mã vân tay hợp đồng để gửi xác nhận.
        </Banner>
      )}
      <div className="flex flex-wrap gap-2">
        {exit.concedeAllowed && refund && hash && (
          <Button
            variant={choice === "concede" ? "default" : "outline"}
            disabled={request.busy}
            onClick={() => setChoice("concede")}
          >
            {role === "BUYER" ? "Rút báo lỗi" : "Nhận lỗi"}
          </Button>
        )}
        {exit.settlementAllowed && !proposedHere && hash && (
          <Button
            variant={choice === "settlement" ? "default" : "outline"}
            disabled={request.busy}
            onClick={() => setChoice("settlement")}
          >
            {proposal ? "Chấp nhận đề xuất" : "Đề xuất thỏa thuận"}
          </Button>
        )}
      </div>
      {choice === "settlement" && !proposal && exit.settlementAllowed && (
        <TextInput
          id="settlement-amount"
          label="Số tiền đề xuất cho bên bán"
          unit="₫"
          inputMode="numeric"
          value={amount}
          onChange={(event) => setAmount(event.target.value)}
          error={
            amount && !parsedAmount
              ? "Nhập số tiền theo đơn vị đồng, tối đa 16 chữ số."
              : undefined
          }
        />
      )}
      {intent && hash && (
        <DisputeOtp
          key={JSON.stringify([
            hash,
            intent,
            proposal?.proposedAt,
            sellerAmount,
            refund,
          ])}
          detail={detail}
          intent={intent}
          hash={hash}
          statement={statement}
          success={
            intent.kind === "settlement" && !proposal
              ? "Đã gửi đề xuất thỏa thuận"
              : "Đã xác nhận kết thúc tranh chấp"
          }
          onDone={() => {
            setChoice(undefined)
            setAmount("")
          }}
        />
      )}
    </Panel>
  )
}
