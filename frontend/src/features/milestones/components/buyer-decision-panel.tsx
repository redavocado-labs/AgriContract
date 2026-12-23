import { useState } from "react"
import { useActionStatement } from "@/features/consents"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { useToast } from "@/shared/ui/toast"
import {
  confirmMilestoneClean,
  flagMilestoneIssue,
  type MilestoneDetail,
} from "../api/milestones"
import { useConsentHash, useMilestoneCommand } from "../hooks/use-milestone"
import {
  milestoneConsent,
  milestoneStatementOf,
  type IssueType,
} from "../lib/milestone-consent"
import { issueTypeLabel } from "../lib/presentation"
import { MilestoneDeltas } from "./delta-rows"
import { ConsentCheckbox, Panel, ServerDeadline } from "./milestone-parts"

export function BuyerDecisionPanel({
  detail,
  inspectionPending,
}: {
  detail: MilestoneDetail
  inspectionPending: boolean
}) {
  const toast = useToast()
  const command = useMilestoneCommand(detail, "buyer-decision")
  const declaration = detail.sellerDeclaration!
  const receipt = detail.buyerReceipt!
  const m = detail.milestone
  const [mode, setMode] = useState<"confirm" | "flag" | null>(null)
  const [issueType, setIssueType] = useState<IssueType | null>(null)
  const [accepted, setAccepted] = useState(false)
  const [closed, setClosed] = useState(
    Date.parse(receipt.confirmWindowClosesAt) <= Date.now()
  )
  const common = {
    milestoneId: m.milestoneId,
    declarationNumber: declaration.declarationNumber,
    sellerDeclaredWeight: declaration.sellerDeclaredWeight,
    buyerReceivedWeight: receipt.buyerReceivedWeight,
  }
  const parts =
    mode === "confirm"
      ? { action: "CONFIRM_CLEAN_RECEIPT" as const, ...common }
      : mode === "flag" && issueType
        ? { action: "FLAG_MILESTONE_ISSUE" as const, ...common, issueType }
        : null
  const hash = useConsentHash(parts)
  const wanted =
    parts &&
    (parts.action === "CONFIRM_CLEAN_RECEIPT"
      ? milestoneStatementOf(parts.action, {
          s: declaration.sellerDeclaredWeight,
          b: receipt.buyerReceivedWeight,
        })
      : milestoneStatementOf(parts.action, { issueType: parts.issueType }))
  const statement = useActionStatement(wanted?.code ?? null, wanted?.values)
  async function submit() {
    if (
      !parts ||
      !accepted ||
      !statement.version ||
      closed ||
      (mode === "confirm" && inspectionPending)
    )
      return
    const consent = await milestoneConsent(parts, statement.version)
    const ok = await command.run(JSON.stringify([parts, consent]), (key) =>
      parts.action === "CONFIRM_CLEAN_RECEIPT"
        ? confirmMilestoneClean(detail.contractId, m.milestoneId, consent, key)
        : flagMilestoneIssue(
            detail.contractId,
            m.milestoneId,
            parts.issueType,
            consent,
            key
          )
    )
    if (ok)
      toast.add({
        title:
          mode === "confirm"
            ? "Đã xác nhận nhận hàng, đợt được tất toán"
            : "Đã gửi báo vấn đề cho bên bán",
        type: "success",
      })
  }
  const choose = (next: "confirm" | "flag") => {
    setMode(next)
    setAccepted(false)
    command.setError("")
  }
  return (
    <Panel
      title="Xác nhận nhận hàng"
      description="Bước 2: xác nhận lô hàng đạt yêu cầu, hoặc báo vấn đề để bên bán phản hồi."
    >
      <ServerDeadline
        label="Hạn xác nhận"
        closesAt={receipt.confirmWindowClosesAt}
        onExpire={() => setClosed(true)}
      />
      <MilestoneDeltas
        committed={m.committedQuantity}
        seller={declaration.sellerDeclaredWeight}
        buyer={receipt.buyerReceivedWeight}
      />
      {inspectionPending && (
        <Banner variant="info">
          Chưa có báo cáo giám định bắt buộc được xác nhận cho đợt này.
        </Banner>
      )}
      {closed ? (
        <Banner variant="info">
          Đã hết hạn xác nhận. Hệ thống tự xác nhận theo số đã ghi nhận nếu đợt
          không có giám định đang chờ.
        </Banner>
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2">
            {!inspectionPending && (
              <ChoiceCard
                icon="check_circle"
                title="Hàng đạt, xác nhận đúng"
                text="Đợt được tất toán ngay theo khối lượng tính tiền."
                selected={mode === "confirm"}
                onClick={() => choose("confirm")}
              />
            )}
            <ChoiceCard
              icon="flag"
              title="Báo vấn đề"
              text="Tiền đợt vẫn được giữ tới khi bên bán phản hồi hoặc có kết quả giám định."
              selected={mode === "flag"}
              onClick={() => choose("flag")}
            />
          </div>
          {mode === "flag" && (
            <div className="space-y-2">
              <p id="issue-type" className="text-caption">
                Loại vấn đề <span className="text-danger">*</span>
              </p>
              <RadioGroup
                aria-labelledby="issue-type"
                value={issueType ?? ""}
                onValueChange={(value) => {
                  setIssueType(value as IssueType)
                  setAccepted(false)
                }}
                className="gap-3"
              >
                <RadioButton
                  value="QUANTITY"
                  label={
                    <span>
                      <span className="block">{issueTypeLabel.QUANTITY}</span>
                      <span className="block text-xs text-text-secondary">
                        Chỉ tranh cãi số cân. Bên bán im lặng quá hạn thì đợt
                        tất toán theo số bạn cân.
                      </span>
                    </span>
                  }
                />
                <RadioButton
                  value="QUALITY"
                  label={
                    <span>
                      <span className="block">{issueTypeLabel.QUALITY}</span>
                      <span className="block text-xs text-text-secondary">
                        Giám định kiểm cả khối lượng và chỉ tiêu. Bên bán im
                        lặng thì vẫn chuyển giám định độc lập.
                      </span>
                    </span>
                  }
                />
              </RadioGroup>
            </div>
          )}
          {parts && !(mode === "confirm" && inspectionPending) && (
            <ConsentCheckbox
              statement={statement}
              hash={hash}
              checked={accepted}
              onChange={setAccepted}
              disabled={command.busy}
            />
          )}
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
          {parts && !(mode === "confirm" && inspectionPending) && (
            <Button
              className="w-full sm:w-auto"
              variant={mode === "flag" ? "destructive-solid" : "default"}
              disabled={
                !accepted || !hash || !statement.version || command.busy
              }
              onClick={() => void submit()}
            >
              {command.busy
                ? "Đang gửi…"
                : mode === "confirm"
                  ? "Xác nhận đúng và tất toán"
                  : "Gửi báo vấn đề"}
            </Button>
          )}
        </>
      )}
    </Panel>
  )
}

function ChoiceCard({
  icon,
  title,
  text,
  selected,
  onClick,
}: {
  icon: string
  title: string
  text: string
  selected: boolean
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={onClick}
      className={`flex items-start gap-3 rounded-md bg-surface p-4 text-left ${selected ? "border-[1.5px] border-primary" : "border border-border hover:bg-surface-muted"}`}
    >
      <span
        className={`ms text-money ${selected ? "text-primary" : "text-text-secondary"}`}
      >
        {icon}
      </span>
      <span className="space-y-1">
        <span className="block text-sm font-medium">{title}</span>
        <span className="block text-xs text-text-secondary">{text}</span>
      </span>
    </button>
  )
}
