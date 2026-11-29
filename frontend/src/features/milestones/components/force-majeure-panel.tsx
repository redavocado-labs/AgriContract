import { useState } from "react"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  claimForceMajeure,
  resolveForceMajeure,
  type MilestoneDetail,
} from "../api/milestones"
import {
  useConsentHash,
  useEvidenceSlot,
  useMilestoneCommand,
} from "../hooks/use-milestone"
import {
  milestoneConsent,
  milestoneStatement,
  milestoneStatementVersion,
  type ForceMajeureDecision,
} from "../lib/milestone-consent"
import { canReadMilestoneCase } from "../lib/presentation"
import { ConsentCheckbox, EvidenceGallery, Panel } from "./milestone-parts"

export function ForceMajeureClaimPanel({ detail }: { detail: MilestoneDetail }) {
  const m = detail.milestone
  const slot = useEvidenceSlot(detail)
  const command = useMilestoneCommand(detail, "force-majeure-claim")
  const toast = useToast()
  const [accepted, setAccepted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const hash = useConsentHash(
    slot.fileId
      ? {
          action: "CLAIM_FORCE_MAJEURE",
          milestoneId: m.milestoneId,
          evidenceFileId: slot.fileId,
        }
      : null
  )

  const canClaim =
    m.status === "CREATED" || m.status === "IN_PROGRESS"
  if (!canClaim || detail.forceMajeure) return null

  const ready = Boolean(slot.fileId && hash && accepted && !command.busy)

  async function submit() {
    if (!slot.fileId || !hash || !accepted || command.busy) return
    const consent = await milestoneConsent({
      action: "CLAIM_FORCE_MAJEURE",
      milestoneId: m.milestoneId,
      evidenceFileId: slot.fileId,
    })
    const ok = await command.run(
      JSON.stringify([m.milestoneId, slot.fileId, consent.presentedContentHash]),
      (key) =>
        claimForceMajeure(
          detail.contractId,
          m.milestoneId,
          { evidenceFileId: slot.fileId!, consent },
          key
        )
    )
    if (!ok) return
    setConfirmOpen(false)
    setAccepted(false)
    slot.clear()
    toast.add({
      title: "Đã gửi yêu cầu bất khả kháng cho đợt giao",
      type: "success",
    })
  }

  return (
    <Panel
      title="Khai sự kiện bất khả kháng"
      description="Áp dụng khi thiên tai lớn, dịch bệnh hoặc lệnh cấm của cơ quan nhà nước khiến không thể giao hàng. Mất mùa hoặc sâu bệnh thông thường không đủ điều kiện."
    >
      <Banner variant="info">
        Bạn khai cho từng đợt bị ảnh hưởng (kể cả đợt tương lai đang chờ khoá tiền). Nếu cùng một sự kiện ảnh hưởng nhiều đợt, hãy gửi yêu cầu riêng ở mỗi đợt; các đợt còn lại vẫn giao bình thường.
      </Banner>
      <EvidenceUploader
        label="Bằng chứng bất khả kháng (xác nhận UBND/chính quyền, ảnh, văn bản)"
        value={slot.item}
        onSelect={slot.select}
        disabled={command.busy || slot.pending}
      />
      {slot.fileId && (
        <ConsentCheckbox
          statement={milestoneStatement("CLAIM_FORCE_MAJEURE")}
          version={milestoneStatementVersion("CLAIM_FORCE_MAJEURE")}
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
      <Button
        variant="outline"
        className="w-full sm:w-auto"
        disabled={!ready}
        onClick={() => setConfirmOpen(true)}
      >
        Khai bất khả kháng cho đợt này
      </Button>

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
            để Trọng tài viên thẩm định bằng chứng.
          </p>
          <ul className="list-disc space-y-1 pl-5">
            <li>
              Theo Điều 156 &amp; 351 BLDS 2015, nếu được chấp nhận: không bên nào phải bồi thường hay chịu phạt; tiền đợt đã khoá (nếu có) hoàn về bên mua, hợp đồng giảm xuống đúng phần thực giao.
            </li>
            <li>
              Không tự động miễn nghĩa vụ khi mới khai; cả hai bên đều có quyền khiếu nại quyết định lên giám định cấp 1.5.
            </li>
          </ul>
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
  const canRead = useAuthStore((state) => canReadMilestoneCase(state.roles))
  const command = useMilestoneCommand(detail, "force-majeure-resolve")
  const toast = useToast()

  const [decision, setDecision] = useState<ForceMajeureDecision>("APPROVED")
  const [accepted, setAccepted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const pendingReview = m.status === "FORCE_MAJEURE_PENDING_REVIEW"
  const hash = useConsentHash(
    arbitrator && pendingReview
      ? {
          action: "RESOLVE_FORCE_MAJEURE",
          milestoneId: m.milestoneId,
          decision,
        }
      : null
  )

  if (!pendingReview && !fm) return null

  async function submitDecision() {
    if (!arbitrator || !pendingReview || !hash || !accepted || command.busy) return
    const consent = await milestoneConsent({
      action: "RESOLVE_FORCE_MAJEURE",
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
      }
    >
      {fm && (
        <KeyValueList
          items={[
            {
              label: "Thời điểm bên bán khai",
              value: vietnamTime(fm.claimedAt),
            },
            ...(fm.resolvedAt
              ? [
                  {
                    label: "Thời điểm quyết định",
                    value: vietnamTime(fm.resolvedAt),
                  },
                ]
              : []),
            ...(fm.decision
              ? [
                  {
                    label: "Kết quả xét duyệt",
                    value:
                      fm.decision === "APPROVED"
                        ? "Chấp nhận bất khả kháng (miễn phạt, hoàn tiền đợt cho bên mua nếu đã khoá)"
                        : "Bác yêu cầu (tiếp tục nghĩa vụ giao hàng)",
                  },
                ]
              : []),
          ]}
        />
      )}
      {fm && canRead && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Bằng chứng bất khả kháng</h3>
          <EvidenceGallery
            detail={detail}
            role="SELLER"
            fileIds={[fm.evidenceFileId]}
          />
        </div>
      )}
      {arbitrator && pendingReview && (
        <div className="space-y-4 border-t border-border pt-4">
          <Banner variant="info">
            Bất khả kháng chỉ đạt khi hội đủ 3 điều kiện: khách quan, không thể lường trước và không thể khắc phục dù đã nỗ lực hết mức. Các bên có thể khiếu nại quyết định lên giám định cấp 1.5 (không lên cấp 2).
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
                Miễn giao đợt này, không phạt, không khoá uy tín; hoàn tiền đợt về bên mua (nếu đã khoá).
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
                Chưa đủ căn cứ miễn trách nhiệm; bên bán tiếp tục giao hàng theo tiến độ đợt.
              </p>
            </div>
          </RadioGroup>

          <ConsentCheckbox
            statement={milestoneStatement("RESOLVE_FORCE_MAJEURE", { decision })}
            version={milestoneStatementVersion("RESOLVE_FORCE_MAJEURE")}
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
                  ? "Đợt giao sẽ tất toán miễn phạt do bất khả kháng; nếu tiền đợt đã khoá, hệ thống hoàn trả lại bên mua và không khoá uy tín bên bán."
                  : "Đợt giao quay lại trạng thái chuẩn bị giao hàng bình thường; bên bán vẫn chịu trách nhiệm giao hàng theo hạn đợt."}
              </p>
              {command.error && (
                <Banner role="alert" variant="danger">
                  {command.error}
                </Banner>
              )}
            </div>
          </Modal>
        </div>
      )}
    </Panel>
  )
}
