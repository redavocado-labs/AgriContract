import { useState } from "react"
import type { ParticipantRole } from "@/features/contracts"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  addContestEvidence,
  contestBreachCase,
  type BreachCase,
  type MilestoneDetail,
} from "../api/milestones"
import { useEvidenceSlot, useMilestoneCommand } from "../hooks/use-milestone"
import {
  buildContestPayload,
  canOfferLevel2Contest,
  canSubmitContest,
  contestAction,
  usesInspectionContest,
  type ContestTier,
} from "../lib/contest"
import { EvidenceGallery } from "./milestone-parts"

export function BreachContestForm({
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
    const ok = await command.run(JSON.stringify([action, payload]), (key) =>
      contest
        ? contestBreachCase(
            breach,
            payload.reason,
            payload.evidenceFileIds,
            key,
            {
              ...(payload.tier ? { tier: payload.tier } : {}),
              ...(payload.tier === "LEVEL_2"
                ? { level2CostAcknowledged: payload.level2CostAcknowledged }
                : {}),
            }
          )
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
                  label={
                    <span className="font-medium">Giám định lại cấp 1.5</span>
                  }
                />
                <p className="mt-1.5 pl-6 text-xs text-text-secondary">
                  Tổ chức giám định trong nước (Vinacontrol/Quatest) giám định
                  lần 2. Nhanh, chi phí thấp hơn.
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
