import { useState } from "react"
import { useActionStatement } from "@/features/consents"
import { contractError } from "@/features/contracts"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { useToast } from "@/shared/ui/toast"
import { claimForceMajeure, type MilestoneDetail } from "../api/milestones"
import {
  useConsentHash,
  useEvidenceSlot,
  useMilestoneCommand,
} from "../hooks/use-milestone"
import {
  milestoneConsent,
} from "../lib/milestone-consent"
import { vietnamTodayYmd } from "../lib/presentation"
import {
  ForceMajeureClaimConfirmModal,
  ForceMajeureClaimFields,
} from "./force-majeure-claim-fields"
import { ConsentCheckbox, Panel } from "./milestone-parts"

const WEIGHT_3_DECIMALS = /^\d+(?:\.\d{1,3})?$/

export function ForceMajeureClaimPanel({
  detail,
  reportWindowDays = 3,
}: {
  detail: MilestoneDetail
  reportWindowDays?: number
}) {
  const m = detail.milestone
  const fm = detail.forceMajeure
  const slot = useEvidenceSlot(detail)
  const command = useMilestoneCommand(detail, "force-majeure-claim")
  const toast = useToast()

  const isReclaim = fm?.decision === "REJECTED"
  const [expanded, setExpanded] = useState(false)
  const [eventKnownOn, setEventKnownOn] = useState("")
  const [remainingText, setRemainingText] = useState("0")
  const [lateReason, setLateReason] = useState("")
  const [lateReasonError, setLateReasonError] = useState("")
  const [files, setFiles] = useState<string[]>([])
  const [accepted, setAccepted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const claimsLeft =
    detail.forceMajeureClaimsLeft ??
    (fm ? (fm.decision === "REJECTED" && fm.claimNumber < 2 ? 1 : 0) : 2)
  const canClaimStatus =
    m.status === "CREATED" ||
    m.status === "IN_PROGRESS" ||
    m.status === "SELLER_WEIGHED"

  const selectedFiles = [
    ...new Set([...files, ...(slot.fileId ? [slot.fileId] : [])]),
  ]

  const trimmedRemaining = remainingText.trim()
  const parsedRemaining = Number(trimmedRemaining)
  const remainingValid =
    trimmedRemaining !== "" &&
    WEIGHT_3_DECIMALS.test(trimmedRemaining) &&
    Number.isFinite(parsedRemaining) &&
    parsedRemaining >= 0 &&
    parsedRemaining <= m.committedQuantity

  const trimmedLateReason = lateReason.trim()
  const lateReasonValue =
    trimmedLateReason.length > 0 ? trimmedLateReason : null
  const lateReasonWithinLimit = trimmedLateReason.length <= 1000
  const todayYmd = vietnamTodayYmd()
  const knownOnValid =
    /^\d{4}-\d{2}-\d{2}$/.test(eventKnownOn) && eventKnownOn <= todayYmd

  const validInputs =
    knownOnValid &&
    remainingValid &&
    lateReasonWithinLimit &&
    selectedFiles.length >= 1 &&
    selectedFiles.length <= 10 &&
    !slot.pending &&
    !(slot.item && !slot.fileId)

  const statement = useActionStatement("CLAIM_FORCE_MAJEURE_AS_SELLER")
  const hash = useConsentHash(
    validInputs
      ? {
          action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
          milestoneId: m.milestoneId,
          eventKnownOn,
          remainingQuantityKg: trimmedRemaining,
          lateReason: lateReasonValue,
          evidenceFileIds: selectedFiles,
        }
      : null
  )

  if (!canClaimStatus || claimsLeft === 0) {
    return null
  }

  const ready = Boolean(validInputs && hash && accepted && statement.version && !command.busy)

  async function submit() {
    if (!validInputs || !hash || !accepted || !statement.version || command.busy) return
    setLateReasonError("")
    const consent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId: m.milestoneId,
      eventKnownOn,
      remainingQuantityKg: trimmedRemaining,
      lateReason: lateReasonValue,
      evidenceFileIds: selectedFiles,
    }, statement.version)
    const ok = await command.run(
      JSON.stringify([
        m.milestoneId,
        eventKnownOn,
        parsedRemaining,
        selectedFiles,
        lateReasonValue,
        consent.presentedContentHash,
      ]),
      (key) =>
        claimForceMajeure(
          detail.contractId,
          m.milestoneId,
          {
            eventKnownOn,
            remainingQuantityKg: parsedRemaining,
            lateReason: lateReasonValue,
            evidenceFileIds: selectedFiles,
            consent,
          },
          key
        ),
      (failure) => {
        const { status, code, message } = parseApiError(failure)
        if (status === 400 && message.trim()) {
          setConfirmOpen(false)
          if (/lateReason|late claim/i.test(message)) {
            setLateReasonError(message.trim())
          }
          return message.trim()
        }
        if (code === "MILESTONE_ACTION_NOT_ALLOWED" || status === 409) {
          return contractError(failure)
        }
        return contractError(failure)
      }
    )
    if (!ok) return
    setConfirmOpen(false)
    setExpanded(false)
    setAccepted(false)
    setLateReason("")
    setLateReasonError("")
    setFiles([])
    slot.clear()
    toast.add({
      title: "Đã gửi yêu cầu bất khả kháng cho đợt giao",
      type: "success",
    })
  }

  if (isReclaim && !expanded) {
    return (
      <Panel
        title="Báo lại bất khả kháng"
        description="Yêu cầu trước đã bị bác; bạn còn 1 lần báo lại bổ sung bằng chứng cho đợt này."
      >
        <Button
          variant="outline"
          className="w-full sm:w-auto"
          onClick={() => setExpanded(true)}
        >
          Báo bất khả kháng
        </Button>
      </Panel>
    )
  }

  return (
    <Panel
      title={isReclaim ? "Báo lại bất khả kháng" : "Báo sự kiện bất khả kháng"}
      description="Áp dụng khi thiên tai lớn, dịch bệnh hoặc lệnh cấm của cơ quan nhà nước khiến không thể giao hàng."
    >
      <Banner variant="info">
        Bạn khai cho từng đợt bị ảnh hưởng (chưa bắt đầu, đang giao, hoặc đã
        cân). Trong lúc chờ xét, hạn giao tạm dừng và tiền đợt vẫn khoá đúng
        lịch.
      </Banner>

      <ForceMajeureClaimFields
        detail={detail}
        todayYmd={todayYmd}
        reportWindowDays={reportWindowDays}
        busy={command.busy}
        eventKnownOn={eventKnownOn}
        onEventKnownOnChange={(value) => {
          setEventKnownOn(value)
          setAccepted(false)
          command.setError("")
        }}
        remainingText={remainingText}
        onRemainingTextChange={(value) => {
          setRemainingText(value)
          setAccepted(false)
          command.setError("")
        }}
        lateReason={lateReason}
        lateReasonError={lateReasonError}
        onLateReasonChange={(value) => {
          setLateReason(value)
          setLateReasonError("")
          command.setError("")
          setAccepted(false)
        }}
        files={files}
        selectedFiles={selectedFiles}
        onFilesChange={setFiles}
        slot={slot}
      />

      {validInputs && (
        <ConsentCheckbox
          statement={statement}
          hash={hash}
          checked={accepted}
          onChange={setAccepted}
          disabled={command.busy}
        />
      )}

      {command.error && !confirmOpen && (
        <Banner role="alert" variant="danger">
          {command.error}
        </Banner>
      )}

      <div className="flex flex-wrap gap-2">
        {isReclaim && (
          <Button
            type="button"
            variant="outline"
            disabled={command.busy}
            onClick={() => setExpanded(false)}
          >
            Đóng
          </Button>
        )}
        <Button
          variant="outline"
          className="w-full sm:w-auto"
          disabled={!ready}
          onClick={() => setConfirmOpen(true)}
        >
          Báo bất khả kháng
        </Button>
      </div>

      <ForceMajeureClaimConfirmModal
        open={confirmOpen}
        onOpenChange={setConfirmOpen}
        busy={command.busy}
        error={command.error}
        milestoneIndex={m.milestoneIndex}
        parsedRemaining={parsedRemaining}
        onSubmit={() => void submit()}
      />
    </Panel>
  )
}
