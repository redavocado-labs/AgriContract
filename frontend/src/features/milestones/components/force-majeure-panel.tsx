import { useState } from "react"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  claimForceMajeure,
  resolveForceMajeure,
  type MilestoneDetail,
} from "../api/milestones"
import {
  useConsentHash,
  useEvidenceSlot,
  useMilestoneBreachCase,
  useMilestoneCommand,
} from "../hooks/use-milestone"
import { isBreachPending } from "../lib/contest"
import {
  displayKg,
  milestoneConsent,
  milestoneStatement,
  milestoneStatementVersion,
  type ForceMajeureDecision,
} from "../lib/milestone-consent"
import {
  addVietnamBusinessDays,
  canReadMilestoneCase,
  isVietnamDayPassed,
  vietnamTodayYmd,
} from "../lib/presentation"
import { ConsentCheckbox, EvidenceGallery, Panel } from "./milestone-parts"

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
  const breach = useMilestoneBreachCase(detail)
  const command = useMilestoneCommand(detail, "force-majeure-claim")
  const toast = useToast()

  const isReclaim = fm?.decision === "REJECTED"
  const [expanded, setExpanded] = useState(false)
  const [eventKnownOn, setEventKnownOn] = useState("")
  const [remainingText, setRemainingText] = useState("0")
  const [lateReason, setLateReason] = useState("")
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

  const parsedRemaining = Number(remainingText)
  const remainingValid =
    remainingText.trim() !== "" &&
    Number.isFinite(parsedRemaining) &&
    parsedRemaining >= 0 &&
    parsedRemaining <= m.committedQuantity

  const anchorWindowDays =
    Number.isFinite(reportWindowDays) && reportWindowDays >= 1
      ? Math.floor(reportWindowDays)
      : 3
  // Only before submitting does FE compute the draft deadline to decide lateReason visibility.
  const draftDeadlineYmd = /^\d{4}-\d{2}-\d{2}$/.test(eventKnownOn)
    ? addVietnamBusinessDays(eventKnownOn, anchorWindowDays)
    : null
  const isLate = Boolean(draftDeadlineYmd && isVietnamDayPassed(draftDeadlineYmd))
  const lateReasonValid = !isLate || lateReason.trim().length > 0

  const validInputs =
    /^\d{4}-\d{2}-\d{2}$/.test(eventKnownOn) &&
    remainingValid &&
    lateReasonValid &&
    selectedFiles.length >= 1 &&
    selectedFiles.length <= 10 &&
    !slot.pending &&
    !(slot.item && !slot.fileId)

  const hash = useConsentHash(
    validInputs
      ? {
          action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
          milestoneId: m.milestoneId,
          eventKnownOn,
          remainingQuantityKg: parsedRemaining,
          evidenceFileIds: selectedFiles,
          lateReason: isLate ? lateReason.trim() : "",
        }
      : null
  )

  const breachBlocksFm = Boolean(
    detail.breachCaseId &&
      (breach.isPending ||
        breach.isError ||
        (breach.data &&
          (detail.settlement != null ||
            (isBreachPending(breach.data) &&
              breach.data.breachReasonCode !== "NON_DELIVERY" &&
              breach.data.breachReasonCode !== "FAILURE_TO_RECEIVE") ||
            (!isBreachPending(breach.data) &&
              breach.data.finalBreachingRole !== null &&
              breach.data.breachReasonCode !== "FORCE_MAJEURE"))))
  )

  const pendingClaimExists = Boolean(fm && fm.decision === null)
  if (
    !canClaimStatus ||
    claimsLeft === 0 ||
    pendingClaimExists ||
    fm?.decision === "APPROVED" ||
    breachBlocksFm
  ) {
    return null
  }

  const ready = Boolean(validInputs && hash && accepted && !command.busy)

  async function submit() {
    if (!validInputs || !hash || !accepted || command.busy) return
    const payloadLateReason = isLate ? lateReason.trim() : null
    const consent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE_AS_SELLER",
      milestoneId: m.milestoneId,
      eventKnownOn,
      remainingQuantityKg: parsedRemaining,
      evidenceFileIds: selectedFiles,
      lateReason: payloadLateReason ?? "",
    })
    const ok = await command.run(
      JSON.stringify([
        m.milestoneId,
        eventKnownOn,
        parsedRemaining,
        selectedFiles,
        payloadLateReason,
        consent.presentedContentHash,
      ]),
      (key) =>
        claimForceMajeure(
          detail.contractId,
          m.milestoneId,
          {
            eventKnownOn,
            remainingQuantityKg: parsedRemaining,
            lateReason: payloadLateReason,
            evidenceFileIds: selectedFiles,
            consent,
          },
          key
        )
    )
    if (!ok) return
    setConfirmOpen(false)
    setExpanded(false)
    setAccepted(false)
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
        title="Khai lại bất khả kháng"
        description="Yêu cầu trước đã bị bác; bạn còn 1 lần khai lại bổ sung bằng chứng cho đợt này."
      >
        <Button
          variant="outline"
          className="w-full sm:w-auto"
          onClick={() => setExpanded(true)}
        >
          Khai lại
        </Button>
      </Panel>
    )
  }

  return (
    <Panel
      title={isReclaim ? "Khai lại bất khả kháng" : "Khai sự kiện bất khả kháng"}
      description="Áp dụng khi thiên tai lớn, dịch bệnh hoặc lệnh cấm của cơ quan nhà nước khiến không thể giao hàng."
    >
      <Banner variant="info">
        Bạn khai cho từng đợt bị ảnh hưởng (chưa bắt đầu, đang giao, hoặc đã cân — kể cả khi đang có hồ sơ quá hạn chưa chạy tiền). Trong lúc chờ xét, hạn giao tạm dừng và tiền đợt vẫn khoá đúng lịch.
      </Banner>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <label
            htmlFor="fm-known-on"
            className="block text-[13px] font-medium text-text-primary"
          >
            Ngày bạn biết sự kiện <span className="text-danger">*</span>
          </label>
          <input
            id="fm-known-on"
            type="date"
            required
            max={vietnamTodayYmd()}
            disabled={command.busy}
            value={eventKnownOn}
            onChange={(event) => {
              setEventKnownOn(event.target.value)
              setAccepted(false)
            }}
            className="h-9 w-full rounded-md border border-border-strong bg-surface px-3 text-sm text-text-primary focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          />
        </div>

        <div className="space-y-1.5">
          <label
            htmlFor="fm-remaining-kg"
            className="block text-[13px] font-medium text-text-primary"
          >
            Khối lượng còn giao được (kg) <span className="text-danger">*</span>
          </label>
          <input
            id="fm-remaining-kg"
            type="number"
            min={0}
            max={m.committedQuantity}
            step="any"
            required
            disabled={command.busy}
            value={remainingText}
            onChange={(event) => {
              setRemainingText(event.target.value)
              setAccepted(false)
            }}
            className="h-9 w-full rounded-md border border-border-strong bg-surface px-3 text-sm text-text-primary focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          />
          <p className="text-xs text-text-secondary">
            Nhập 0 nếu mất trắng (cam kết đợt: {displayKg(m.committedQuantity)} kg).
          </p>
        </div>
      </div>

      {isLate && (
        <div className="space-y-2">
          <Banner variant="warning">
            Đã quá hạn khai ({vietnamTime(draftDeadlineYmd!)}). Bạn vẫn nộp được nhưng bắt buộc nêu lý do báo trễ để Arbitrator xem xét.
          </Banner>
          <Textarea
            id="fm-late-reason"
            label="Lý do báo trễ"
            required
            maxLength={1000}
            disabled={command.busy}
            value={lateReason}
            onChange={(event) => {
              setLateReason(event.target.value)
              setAccepted(false)
            }}
          />
        </div>
      )}

      {files.length > 0 && (
        <div className="space-y-2">
          <EvidenceGallery detail={detail} role="SELLER" fileIds={files} />
          <Button
            type="button"
            variant="ghost"
            disabled={command.busy}
            onClick={() => setFiles([])}
          >
            Bỏ các tệp đã chọn
          </Button>
        </div>
      )}

      {files.length < 10 && (
        <EvidenceUploader
          label="Bằng chứng bất khả kháng (1–10 tệp: giấy xác nhận xã/huyện, ảnh, tin tức)"
          value={slot.item}
          onSelect={slot.select}
          disabled={command.busy || slot.pending}
        />
      )}

      {slot.item && !slot.pending && (
        <Button
          type="button"
          variant="outline"
          disabled={command.busy}
          onClick={() => {
            if (slot.fileId) setFiles(selectedFiles)
            slot.clear()
          }}
        >
          {slot.fileId ? "Giữ tệp và chọn thêm" : "Bỏ tệp này"}
        </Button>
      )}

      {validInputs && (
        <ConsentCheckbox
          statement={milestoneStatement("CLAIM_FORCE_MAJEURE_AS_SELLER")}
          version={milestoneStatementVersion("CLAIM_FORCE_MAJEURE_AS_SELLER")}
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
          Khai bất khả kháng cho đợt này
        </Button>
      </div>

      <Modal
        open={confirmOpen}
        onOpenChange={(open) => !command.busy && setConfirmOpen(open)}
        title="Xác nhận gửi yêu cầu bất khả kháng?"
        footer={
          <>
            <Button
              variant="outline"
              disabled={command.busy}
              onClick={() => setConfirmOpen(false)}
            >
              Xem lại
            </Button>
            <Button disabled={command.busy} onClick={() => void submit()}>
              {command.busy ? "Đang gửi…" : "Gửi yêu cầu"}
            </Button>
          </>
        }
      >
        <div className="space-y-2.5">
          <p>
            Đợt {m.milestoneIndex} sẽ chuyển sang trạng thái{" "}
            <strong className="text-text-primary">Chờ xét bất khả kháng</strong>{" "}
            với khối lượng còn giao được{" "}
            <strong className="text-text-primary">
              {displayKg(parsedRemaining)} kg
            </strong>
            .
          </p>
          <p className="text-sm text-text-secondary">
            Hạn giao tạm dừng trong lúc chờ xét; tiền đợt vẫn khoá đúng lịch. Nếu được duyệt với 0 kg thì đợt kết thúc hoàn tiền mua; nếu còn giao được thì đợt tiếp tục với cam kết mới và phần thiếu được miễn phạt.
          </p>
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
        </div>
      </Modal>
    </Panel>
  )
}

export function ForceMajeureReviewPanel({
  detail,
  arbitrator,
}: {
  detail: MilestoneDetail
  arbitrator: boolean
}) {
  const fm = detail.forceMajeure
  const m = detail.milestone
  const { userId, roles } = useAuthStore()
  const canRead = canReadMilestoneCase(roles)
  const command = useMilestoneCommand(detail, "force-majeure-resolve")
  const toast = useToast()

  const isContestedReview = Boolean(
    fm && fm.status === "UNDER_REVIEW" && fm.contestStatus === "CONTESTED"
  )
  // Per D127 / PR #819, check resolvedBy via getBreachCase(forceMajeureClaimId) for contested claims.
  const fmCase = useMilestoneBreachCase(
    detail,
    arbitrator && isContestedReview ? fm?.forceMajeureClaimId : null
  )

  const [decision, setDecision] = useState<ForceMajeureDecision>("APPROVED")
  const [accepted, setAccepted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const pendingReview =
    m.status === "FORCE_MAJEURE_PENDING_REVIEW" ||
    fm?.status === "REPORTED" ||
    fm?.status === "UNDER_REVIEW"
  const sameArbitratorLocked = Boolean(
    arbitrator &&
      isContestedReview &&
      fmCase.data?.resolvedBy &&
      fmCase.data.resolvedBy === userId
  )
  const hash = useConsentHash(
    arbitrator && pendingReview && !sameArbitratorLocked
      ? {
          action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
          milestoneId: m.milestoneId,
          decision,
        }
      : null
  )

  if (!pendingReview && !fm) return null

  const remaining = fm?.remainingQuantityKg ?? 0

  async function submitDecision() {
    if (
      !arbitrator ||
      !pendingReview ||
      sameArbitratorLocked ||
      !hash ||
      !accepted ||
      command.busy
    )
      return
    const consent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
      milestoneId: m.milestoneId,
      decision,
    })
    const ok = await command.run(
      JSON.stringify([m.milestoneId, decision, consent.presentedContentHash]),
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
    <Panel
      title="Hồ sơ bất khả kháng"
      aside={
        <div className="flex flex-wrap items-center gap-2">
          {fm?.late && <StatusBadge variant="warning">Báo trễ</StatusBadge>}
          {isContestedReview && (
            <StatusBadge variant="warning">Phản đối chờ xét lại</StatusBadge>
          )}
          <StatusBadge
            variant={
              pendingReview
                ? "warning"
                : fm?.decision === "APPROVED"
                  ? "success"
                  : "danger"
            }
          >
            {pendingReview
              ? "Chờ trọng tài xét"
              : fm?.decision === "APPROVED"
                ? "Đã chấp nhận"
                : "Đã bác yêu cầu"}
          </StatusBadge>
        </div>
      }
    >
      {fm && (
        <KeyValueList
          items={[
            {
              label: "Lần khai",
              value: `Lần ${fm.claimNumber}`,
            },
            {
              label: "Ngày bên bán biết sự kiện",
              value: vietnamTime(fm.eventKnownOn),
            },
            {
              label: "Hạn khai báo sự kiện",
              value: vietnamTime(fm.reportDeadline),
            },
            {
              label: "Khối lượng còn giao được",
              value: `${displayKg(fm.remainingQuantityKg)} / ${displayKg(fm.committedQuantity)} kg`,
            },
            {
              label: "Thời điểm bên bán gửi",
              value: vietnamTime(fm.claimedAt),
            },
            ...(fm.lateReason
              ? [
                  {
                    label: "Lý do báo trễ",
                    value: fm.lateReason,
                  },
                ]
              : []),
            ...(fm.resolvedAt
              ? [
                  {
                    label: "Thời điểm quyết định",
                    value: vietnamTime(fm.resolvedAt),
                  },
                ]
              : []),
          ]}
        />
      )}

      {fm?.decision === "APPROVED" && remaining === 0 && (
        <Banner variant="info">
          Đợt kết thúc do bất khả kháng: hoàn tiền đợt cho bên mua, không bên nào bị phạt.
        </Banner>
      )}
      {fm?.decision === "APPROVED" && remaining > 0 && (
        <Banner variant="info">
          Đợt tiếp tục với khối lượng cam kết mới {displayKg(remaining)} kg; phần thiếu được miễn phạt.
        </Banner>
      )}
      {fm?.decision === "REJECTED" && (
        <Banner variant="warning">
          Yêu cầu bất khả kháng bị bác; đợt tiếp tục theo hợp đồng. Hạn giao mới: {vietnamTime(m.effectiveDeliveryDeadline)}.
        </Banner>
      )}
      {fm?.status === "RESOLVED" && fm.contestStatus === "CONTESTED" && (
        <Banner variant="info">
          Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài VIAC hoặc toà án.
        </Banner>
      )}

      {fm && fm.evidenceFileIds.length > 0 && canRead && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Bằng chứng bất khả kháng</h3>
          <EvidenceGallery
            detail={detail}
            role="SELLER"
            fileIds={fm.evidenceFileIds}
          />
        </div>
      )}

      {arbitrator && pendingReview && (
        isContestedReview && fmCase.isPending ? (
          <Skeleton className="h-32" />
        ) : sameArbitratorLocked ? (
          <Banner variant="warning">
            Hồ sơ bị phản đối phải do Arbitrator khác xét lại.
          </Banner>
        ) : (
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
                  label={
                    <span className="font-medium">
                      Chấp nhận bất khả kháng
                    </span>
                  }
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
                    <span className="font-medium">
                      Bác yêu cầu bất khả kháng
                    </span>
                  }
                />
                <p className="mt-1 pl-6 text-xs text-text-secondary">
                  Đợt tiếp tục theo hợp đồng; cộng lại thời gian chờ xét vào hạn giao (bên bán được khai lại 1 lần nếu mới là lần đầu).
                </p>
              </div>
            </RadioGroup>

            <ConsentCheckbox
              statement={milestoneStatement("RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR")}
              version={milestoneStatementVersion("RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR")}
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
      )}
    </Panel>
  )
}
