import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { useToast } from "@/shared/ui/toast"
import { resolveForceMajeure, type MilestoneDetail } from "../api/milestones"
import { useConsentHash, useMilestoneCommand } from "../hooks/use-milestone"
import {
  displayKg,
  milestoneConsent,
  milestoneStatement,
  milestoneStatementVersion,
  type ForceMajeureDecision,
} from "../lib/milestone-consent"
import { ConsentCheckbox } from "./milestone-parts"

export function ForceMajeureDecisionForm({
  detail,
  forceMajeureClaimId,
  remaining,
  isContestedReview,
}: {
  detail: MilestoneDetail
  forceMajeureClaimId: string | undefined
  remaining: number
  isContestedReview: boolean
}) {
  const m = detail.milestone
  const command = useMilestoneCommand(detail, "force-majeure-resolve")
  const toast = useToast()

  const [decision, setDecision] = useState<ForceMajeureDecision>("APPROVED")
  const [accepted, setAccepted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const hash = useConsentHash(
    forceMajeureClaimId
      ? {
          action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
          milestoneId: m.milestoneId,
          forceMajeureClaimId,
          decision,
        }
      : null
  )

  async function submitDecision() {
    if (!forceMajeureClaimId || !hash || !accepted || command.busy) return
    const consent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId: m.milestoneId,
      forceMajeureClaimId,
      decision,
    })
    const ok = await command.run(
      JSON.stringify([
        m.milestoneId,
        forceMajeureClaimId,
        decision,
        consent.presentedContentHash,
      ]),
      (key) =>
        resolveForceMajeure(
          detail.contractId,
          m.milestoneId,
          { decision, consent },
          key
        )
    )
    if (!ok) return
    setConfirmOpen(false)
    setAccepted(false)
    toast.add({
      title:
        decision === "APPROVED"
          ? "Đã chấp nhận yêu cầu bất khả kháng"
          : "Đã bác yêu cầu bất khả kháng",
      type: "success",
    })
  }

  return (
    <div className="space-y-4 border-t border-border pt-4">
      <Banner variant="info">
        {isContestedReview
          ? "Hồ sơ đang được Trọng tài viên khác xét lại sau phản đối; kết luận lần này là quyết định cuối cùng."
          : "Các bên có quyền phản đối quyết định bất khả kháng trong 2 ngày làm việc (chuyển Trọng tài viên khác xét lại một lần cuối)."}
      </Banner>
      <RadioGroup
        value={decision}
        onValueChange={(value) => {
          setDecision(value === "REJECTED" ? "REJECTED" : "APPROVED")
          setAccepted(false)
        }}
        className="grid gap-3 sm:grid-cols-2"
      >
        <div className="rounded-md border border-border bg-page-bg p-3">
          <RadioButton
            value="APPROVED"
            disabled={command.busy}
            label={<span className="font-medium">Chấp nhận bất khả kháng</span>}
          />
          <p className="mt-1 pl-6 text-xs text-text-secondary">
            {remaining === 0
              ? "Kết thúc đợt (0 kg), hoàn tiền đợt cho bên mua, không phạt."
              : `Giảm cam kết xuống ${displayKg(remaining)} kg và miễn phạt phần thiếu.`}
          </p>
        </div>
        <div className="rounded-md border border-border bg-page-bg p-3">
          <RadioButton
            value="REJECTED"
            disabled={command.busy}
            label={
              <span className="font-medium">Bác yêu cầu bất khả kháng</span>
            }
          />
          <p className="mt-1 pl-6 text-xs text-text-secondary">
            Đợt tiếp tục theo hợp đồng; cộng lại thời gian chờ xét vào hạn giao
            (bên bán được khai lại 1 lần nếu mới là lần đầu).
          </p>
        </div>
      </RadioGroup>

      <ConsentCheckbox
        statement={milestoneStatement("RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR")}
        version={milestoneStatementVersion(
          "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR"
        )}
        hash={hash}
        checked={accepted}
        onChange={setAccepted}
        disabled={command.busy}
      />
      {command.error && !confirmOpen && (
        <Banner role="alert" variant="danger">
          {command.error}
        </Banner>
      )}
      <Button
        className="w-full sm:w-auto"
        disabled={!accepted || !hash || command.busy}
        onClick={() => setConfirmOpen(true)}
      >
        Gửi quyết định bất khả kháng
      </Button>

      <Modal
        open={confirmOpen}
        onOpenChange={(open) => !command.busy && setConfirmOpen(open)}
        title={
          decision === "APPROVED"
            ? "Xác nhận chấp nhận bất khả kháng?"
            : "Xác nhận bác yêu cầu bất khả kháng?"
        }
        footer={
          <>
            <Button
              variant="outline"
              disabled={command.busy}
              onClick={() => setConfirmOpen(false)}
            >
              Xem lại
            </Button>
            <Button
              disabled={command.busy}
              onClick={() => void submitDecision()}
            >
              {command.busy ? "Đang gửi…" : "Xác nhận quyết định"}
            </Button>
          </>
        }
      >
        <div className="space-y-2">
          <p>
            {decision === "APPROVED"
              ? remaining === 0
                ? "Đợt kết thúc do bất khả kháng: hoàn tiền đợt cho bên mua, không bên nào bị phạt."
                : `Đợt tiếp tục với khối lượng cam kết mới ${displayKg(remaining)} kg; phần thiếu được miễn phạt.`
              : "Yêu cầu bất khả kháng bị bác; đợt tiếp tục theo hợp đồng với hạn giao được cộng bù thời gian chờ xét."}
          </p>
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
        </div>
      </Modal>
    </div>
  )
}
