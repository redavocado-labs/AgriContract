import { useState } from "react"
import {
  breachReasonLabel,
  contractError,
  decisionSourceLabels,
  type ParticipantRole,
} from "@/features/contracts"
import { Level2StatusCard } from "@/features/level2-inspection"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { Skeleton } from "@/shared/ui/skeleton"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  addContestEvidence,
  contestBreachCase,
  type BreachCase,
  type MilestoneDetail,
} from "../api/milestones"
import {
  useEvidenceSlot,
  useMilestoneBreachCase,
  useMilestoneCommand,
} from "../hooks/use-milestone"
import { displayKg } from "../lib/milestone-consent"
import { breachStatusLabel } from "../lib/presentation"
import {
  buildContestPayload,
  canOfferLevel2Contest,
  canSubmitContest,
  contestAction,
  contestTierBannerLabel,
  usesInspectionContest,
  type ContestTier,
} from "../lib/contest"
import { EvidenceGallery, Panel, ServerDeadline } from "./milestone-parts"

const disposition = {
  CONFORMING: "Đạt chất lượng",
  PARTIALLY_CONFORMING: "Đạt một phần",
  NON_CONFORMING: "Không đạt",
}
const partyLabel = { BUYER: "Bên mua", SELLER: "Bên bán" }

export function BreachCasePanel({
  detail,
  role,
  canAct,
  level2InspectorOrg,
  breachCaseId,
}: {
  detail: MilestoneDetail
  role: ParticipantRole
  canAct: boolean
  level2InspectorOrg?: string | null
  breachCaseId?: string | null
}) {
  const query = useMilestoneBreachCase(detail, breachCaseId)
  if (query.isPending) return <Skeleton className="h-36" />
  if (query.isError)
    return (
      <Panel title="Hồ sơ tranh chấp">
        <Banner variant="danger" role="alert">
          {contractError(query.error)}
        </Banner>
        <Button variant="outline" onClick={() => void query.refetch()}>
          Tải lại hồ sơ
        </Button>
      </Panel>
    )
  const breach = query.data
  return (
    <BreachDetail
      key={breach.breachCaseId}
      breach={breach}
      detail={detail}
      role={role}
      canAct={canAct}
      level2InspectorOrg={level2InspectorOrg}
    />
  )
}

function BreachDetail({
  breach,
  detail,
  role,
  canAct,
  level2InspectorOrg,
}: {
  breach: BreachCase
  detail: MilestoneDetail
  role: ParticipantRole
  canAct: boolean
  level2InspectorOrg?: string | null
}) {
  const [expiredDeadline, setExpiredDeadline] = useState<string | null>(null)
  const fm = detail.forceMajeure
  const fmNotFinal = Boolean(
    fm &&
      (fm.status !== "RESOLVED" ||
        fm.contestStatus === "OPEN" ||
        fm.contestStatus === "CONTESTED")
  )
  const isHeldByFm = Boolean(fmNotFinal && fm?.heldBreachCaseId === breach.breachCaseId)
  const fmDecision = fm?.decision ?? null
  const action =
    canAct && !isHeldByFm
      ? contestAction(
          breach,
          detail.milestone.status,
          role,
          undefined,
          fmDecision
        )
      : null
  const report = breach.computedResolution
  return (
    <Panel
      title="Hồ sơ tranh chấp"
      description={breachStatusLabel[breach.status]}
    >
      {isHeldByFm && (
        <Banner variant="warning">
          Kết luận đang tạm giữ chờ xét bất khả kháng.
        </Banner>
      )}
      <KeyValueList
        items={[
          {
            label: "Lý do hồ sơ",
            value: breachReasonLabel(breach.breachReasonCode),
          },
          ...(breach.decisionSource
            ? [
                {
                  label: "Nguồn quyết định",
                  value: decisionSourceLabels[breach.decisionSource],
                },
              ]
            : []),
        ]}
      />
      {breach.breachReasonCode === "SHORTFALL" && breach.requestedBy === "SYSTEM" && (
        <Banner variant="info">
          Hệ thống tự mở hồ sơ do giao thiếu vượt 5 % so với cam kết. Tiền theo số thực giao đã tất toán; nếu Trọng tài viên kết luận bên bán có lỗi, mức phạt chỉ tính trên giá trị phần thiếu.
        </Banner>
      )}
      {(breach.breachReasonCode === "LATE_DELIVERY" ||
        breach.breachReasonCode === "SIDE_SELLING" ||
        breach.breachReasonCode === "WRONGFUL_REJECTION") && (
        <Banner variant="info">
          Arbitrator chỉ kết luận bên có lỗi và ảnh hưởng uy tín. Yêu cầu bồi thường tiền cho các lỗi này thực hiện qua trọng tài VIAC hoặc toà án; hồ sơ trên nền tảng được giữ làm bằng chứng.
        </Banner>
      )}
      {breach.decisionSource === "SYSTEM" && breach.contestStatus === "OPEN" && (
        <Banner variant="warning">
          Quyết định do hệ thống tự kết luận (quá hạn). Bên bị quy lỗi có 2 ngày làm việc để phản đối nếu có lý do chính đáng.
        </Banner>
      )}
      {breach.breachReasonCode === "FAILURE_TO_RECEIVE" &&
        detail.sellerDeclaration && (
          <div className="space-y-2">
            <h3 className="text-sm font-medium">
              Ảnh cân và chứng từ giao hàng bên bán đã nộp
            </h3>
            <EvidenceGallery
              detail={detail}
              role="SELLER"
              fileIds={[
                detail.sellerDeclaration.sellerEvidenceFileId,
                detail.sellerDeclaration.deliveryCertificateFileId,
              ]}
            />
            {!detail.sellerDeclaration.deliveryCertificateFileId && (
              <p className="text-xs text-text-secondary">
                Bên bán chưa nộp chứng từ giao hàng (chỉ có ảnh phiếu cân).
              </p>
            )}
          </div>
        )}
      {report && (
        <KeyValueList
          items={[
            {
              label: "Mã báo cáo giám định",
              stackOnNarrow: true,
              value: (
                <span className="font-mono text-xs @sm:text-sm">
                  {report.inspectionReportId}
                </span>
              ),
            },
            {
              label: "Khối lượng chấp nhận",
              value: (
                <span className="whitespace-nowrap">
                  {displayKg(report.acceptedQuantityKg)} kg
                </span>
              ),
            },
            ...(report.qualityDisposition
              ? [
                  {
                    label: "Chất lượng",
                    value: disposition[report.qualityDisposition],
                  },
                ]
              : []),
            {
              label: "Tiền bên bán nhận",
              stackOnNarrow: true,
              value: (
                <MoneyDisplay
                  className="text-sm @sm:text-base"
                  amount={report.sellerEntitlementAmount}
                />
              ),
            },
            {
              label: "Tiền bên mua được hoàn",
              stackOnNarrow: true,
              value: (
                <MoneyDisplay
                  className="text-sm @sm:text-base"
                  amount={report.buyerRefundAmount}
                />
              ),
            },
          ]}
        />
      )}
      {breach.resolvedAt && (
        <KeyValueList
          items={[
            {
              label: "Thời điểm quyết định",
              stackOnNarrow: true,
              value: vietnamTime(breach.resolvedAt),
            },
            {
              label:
                breach.breachReasonCode === "FORCE_MAJEURE"
                  ? "Bên được phản đối"
                  : "Bên bị quy lỗi",
              value:
                breach.breachReasonCode === "FORCE_MAJEURE"
                  ? detail.forceMajeure?.decision === "APPROVED"
                    ? "Bên mua"
                    : detail.forceMajeure?.decision === "REJECTED"
                      ? "Bên bán"
                      : "Không có"
                  : breach.finalBreachingRole
                    ? partyLabel[breach.finalBreachingRole]
                    : "Không có bên bị quy lỗi",
            },
          ]}
        />
      )}
      {breach.contestStatus === "OPEN" && breach.contestDeadline && (
        <ServerDeadline
          key={breach.contestDeadline}
          label="Hạn phản đối"
          closesAt={breach.contestDeadline}
          onExpire={() => setExpiredDeadline(breach.contestDeadline)}
        />
      )}
      {breach.contestStatus === "CONTESTED" && (
        <div className="space-y-3">
          {usesInspectionContest(breach) ? (
            <>
              <Banner variant="info">
                {detail.milestone.status === "SETTLED"
                  ? "Hồ sơ đã được xử lý sau phản đối."
                  : breach.status === "UNDER_REVIEW"
                    ? "Đã có kết quả giám định lần hai, đang chờ trọng tài duyệt."
                    : `${contestTierBannerLabel(breach.contestTier, level2InspectorOrg)}. Kết quả lần giám định này là kết quả cuối cùng.`}
              </Banner>
              {breach.contestTier === "LEVEL_2" && (
                <Level2StatusCard
                  contractId={detail.contractId}
                  milestoneId={detail.milestone.milestoneId}
                  fallbackOrg={level2InspectorOrg}
                  showPartyNote
                />
              )}
            </>
          ) : (
            <Banner variant="info">
              {breach.status === "RESOLVED"
                ? "Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài VIAC hoặc toà án."
                : "Đã gửi phản đối. Hồ sơ đang chờ Trọng tài viên khác xem xét và kết luận lần hai."}
            </Banner>
          )}
        </div>
      )}
      {action &&
        (action !== "contest" ||
          expiredDeadline !== breach.contestDeadline) && (
          <ContestForm
            key={action}
            action={action}
            detail={detail}
            breach={breach}
            role={role}
            level2InspectorOrg={level2InspectorOrg}
          />
        )}
    </Panel>
  )
}

function ContestForm({
  action,
  breach,
  detail,
  role,
  level2InspectorOrg,
}: {
  action: "contest" | "evidence"
  breach: BreachCase
  detail: MilestoneDetail
  role: ParticipantRole
  level2InspectorOrg?: string | null
}) {
  const command = useMilestoneCommand(detail, "breach-contest")
  const slot = useEvidenceSlot(detail)
  const toast = useToast()
  const [reason, setReason] = useState("")
  const [files, setFiles] = useState<string[]>([])
  const [tier, setTier] = useState<ContestTier>("LEVEL_1_5")
  const [costAck, setCostAck] = useState(false)
  const selected = [
    ...new Set([...files, ...(slot.fileId ? [slot.fileId] : [])]),
  ]
  const contest = action === "contest"
  const inspectionContest = usesInspectionContest(breach)
  const level2Available =
    contest &&
    inspectionContest &&
    canOfferLevel2Contest(breach, level2InspectorOrg)
  const effectiveTier: ContestTier | undefined = !inspectionContest
    ? undefined
    : level2Available
      ? tier
      : "LEVEL_1_5"
  const ready = canSubmitContest({
    action,
    reason,
    selectedEvidenceCount: selected.length,
    tier: effectiveTier,
    level2CostAcknowledged: costAck,
    uploadPending: slot.pending,
    hasUnreadyPendingItem: Boolean(slot.item && !slot.fileId),
  })
  async function submit() {
    if (
      !ready ||
      contestAction(
        breach,
        detail.milestone.status,
        role,
        undefined,
        detail.forceMajeure?.decision ?? null
      ) !== action
    )
      return
    const payload = buildContestPayload({
      reason,
      evidenceFileIds: selected,
      tier: effectiveTier,
      level2CostAcknowledged: costAck,
    })
    const ok = await command.run(
      JSON.stringify([action, payload]),
      (key) =>
        contest
          ? contestBreachCase(breach, payload.reason, payload.evidenceFileIds, key, {
              ...(payload.tier ? { tier: payload.tier } : {}),
              ...(payload.tier === "LEVEL_2"
                ? { level2CostAcknowledged: payload.level2CostAcknowledged }
                : {}),
            })
          : addContestEvidence(breach, selected, key)
    )
    if (!ok) return
    setFiles([])
    slot.clear()
    toast.add({
      title: contest ? "Đã gửi phản đối" : "Đã bổ sung bằng chứng",
      type: "success",
    })
  }
  return (
    <form
      className="space-y-4 border-t border-border pt-4"
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
    >
      {contest && inspectionContest && (
        <div className="space-y-3">
          <p className="text-sm font-medium text-text-primary">
            Hình thức giám định khi phản đối
          </p>
          {level2Available ? (
            <RadioGroup
              value={effectiveTier}
              onValueChange={(value) => {
                const next = value === "LEVEL_2" ? "LEVEL_2" : "LEVEL_1_5"
                setTier(next)
                if (next !== "LEVEL_2") setCostAck(false)
              }}
              className="grid gap-3 sm:grid-cols-2"
            >
              <div
                className={cn(
                  "rounded-md border p-3 transition-colors",
                  effectiveTier === "LEVEL_1_5"
                    ? "border-primary bg-primary-tint/40"
                    : "border-border bg-surface"
                )}
              >
                <RadioButton
                  value="LEVEL_1_5"
                  disabled={command.busy}
                  label={<span className="font-medium">Giám định lại cấp 1.5</span>}
                />
                <p className="mt-1.5 pl-6 text-xs text-text-secondary">
                  Tổ chức giám định trong nước (Vinacontrol/Quatest) giám định lần
                  2. Nhanh, chi phí thấp hơn.
                </p>
              </div>
              <div
                className={cn(
                  "rounded-md border p-3 transition-colors",
                  effectiveTier === "LEVEL_2"
                    ? "border-primary bg-primary-tint/40"
                    : "border-border bg-surface"
                )}
              >
                <RadioButton
                  value="LEVEL_2"
                  disabled={command.busy}
                  label={
                    <span className="font-medium">
                      Giám định cấp 2 – {level2InspectorOrg}
                    </span>
                  }
                />
                <p className="mt-1.5 pl-6 text-xs text-text-secondary">
                  Tổ chức giám định quốc tế đã ghi trong hợp đồng. Mất khoảng 10
                  ngày làm việc, chi phí cao.
                </p>
              </div>
            </RadioGroup>
          ) : (
            <div className="rounded-md border border-primary bg-primary-tint/40 p-3">
              <p className="text-sm font-medium text-text-primary">
                Giám định lại cấp 1.5
              </p>
              <p className="mt-1 text-xs text-text-secondary">
                Tổ chức giám định trong nước (Vinacontrol/Quatest) giám định lần
                2. Nhanh, chi phí thấp hơn.
              </p>
            </div>
          )}

          <p className="text-xs text-text-secondary">
            Chi phí giám định do bên thua chịu (điều khoản đã ký). Kết quả lần
            giám định này là kết quả cuối cùng, không phản đối tiếp được.
          </p>

          {effectiveTier === "LEVEL_2" && level2InspectorOrg && (
            <div className="rounded-sm border border-border bg-page-bg p-3">
              <Checkbox
                checked={costAck}
                disabled={command.busy}
                onCheckedChange={(checked) => setCostAck(Boolean(checked))}
                label={
                  <span>
                    Tôi hiểu giám định cấp 2 do {level2InspectorOrg} thực hiện,
                    mất khoảng 10 ngày làm việc, và nếu thua tôi chịu chi phí
                    giám định.
                  </span>
                }
              />
            </div>
          )}
        </div>
      )}
      {contest && (
        <Textarea
          id="contest-reason"
          label="Lý do phản đối"
          required
          maxLength={1000}
          disabled={command.busy}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
        />
      )}
      {files.length > 0 && (
        <EvidenceGallery detail={detail} role={role} fileIds={files} />
      )}
      {files.length > 0 && (
        <Button
          type="button"
          variant="ghost"
          disabled={command.busy}
          onClick={() => setFiles([])}
        >
          Bỏ các tệp đã chọn
        </Button>
      )}
      {files.length < 10 && (
        <EvidenceUploader
          label={contest ? "Bằng chứng (không bắt buộc)" : "Bằng chứng bổ sung"}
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
            if (slot.fileId) setFiles(selected)
            slot.clear()
          }}
        >
          {slot.fileId ? "Giữ tệp và chọn thêm" : "Bỏ tệp này"}
        </Button>
      )}
      {command.error && (
        <Banner role="alert" variant="danger">
          {command.error}
        </Banner>
      )}
      <div>
        <Button
          type="submit"
          className="w-full sm:w-auto"
          disabled={!ready || command.busy}
        >
          {contest ? "Gửi phản đối" : "Bổ sung bằng chứng"}
        </Button>
      </div>
    </form>
  )
}
