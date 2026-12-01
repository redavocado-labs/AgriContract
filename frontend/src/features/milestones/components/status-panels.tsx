import { useAuthStore } from "@/shared/auth/auth-store"
import { Level2StatusCard } from "@/features/level2-inspection"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import { Stepper } from "@/shared/ui/stepper"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { retryMilestoneFunding, type MilestoneDetail } from "../api/milestones"
import { displayKg } from "../lib/milestone-consent"
import {
  canReadMilestoneCase,
  fundingFailureReasonLabel,
  fundingLabel,
  issueTypeLabel,
  settlementPathLabel,
} from "../lib/presentation"
import { useMilestoneBreachCase, useMilestoneCommand } from "../hooks/use-milestone"
import { contestTierBannerLabel } from "../lib/contest"
import { MilestoneDeltas } from "./delta-rows"
import { EvidenceGallery, Panel, ServerDeadline } from "./milestone-parts"

/** Read-only state for the side that has nothing to do right now. */
export function WaitingPanel({
  title,
  text,
  detail,
  deadline,
}: {
  title: string
  text: string
  detail: MilestoneDetail
  deadline?: { label: string; closesAt: string }
}) {
  const d = detail.sellerDeclaration
  const r = detail.buyerReceipt
  const showEvidence = useAuthStore((state) =>
    canReadMilestoneCase(state.roles)
  )
  return (
    <Panel title={title} description={text}>
      {deadline && (
        <ServerDeadline label={deadline.label} closesAt={deadline.closesAt} />
      )}
      <MilestoneDeltas
        committed={detail.milestone.committedQuantity}
        seller={d?.sellerDeclaredWeight}
        buyer={r?.buyerReceivedWeight}
      />
      {d && showEvidence && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Ảnh cân bên bán</h3>
          <EvidenceGallery
            detail={detail}
            role="SELLER"
            fileIds={[d.sellerEvidenceFileId, d.deliveryCertificateFileId]}
          />
        </div>
      )}
      {r && showEvidence && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Ảnh cân bên mua</h3>
          <EvidenceGallery
            detail={detail}
            role="BUYER"
            fileIds={[r.buyerEvidenceFileId, r.deliveryCertificateFileId]}
          />
        </div>
      )}
    </Panel>
  )
}

export function FundingPanel({
  detail,
  operator,
}: {
  detail: MilestoneDetail
  operator: boolean
}) {
  const m = detail.milestone
  const cure = m.fundingCure ?? null
  const failureReason = m.fundingFailureReason ?? null
  const toast = useToast()
  const command = useMilestoneCommand(detail, "funding")
  const failed = m.fundingStatus === "FUNDING_FAILED"
  const hasFailureContext =
    failed || (m.fundingStatus === "FUNDING_PENDING" && (!!failureReason || !!cure))
  return (
    <Panel
      title="Chờ khoá tiền đợt"
      description="Bên bán không bị tính trễ hạn giao khi tiền đợt chưa khoá xong; hạn giao tự động lùi trong hạn giao cuối."
    >
      <KeyValueList
        items={[
          {
            label: "Trạng thái khoá tiền",
            value: fundingLabel[m.fundingStatus],
          },
          {
            label: "Ngày yêu cầu khoá",
            value: vietnamTime(m.fundingScheduledDate),
          },
          {
            label: "Số tiền đợt",
            value: m.batchAmount ? (
              <MoneyDisplay amount={m.batchAmount} className="text-sm" />
            ) : (
              "Chốt khi yêu cầu khoá"
            ),
          },
          ...(hasFailureContext && failureReason
            ? [
                {
                  label: "Lý do khoá thất bại",
                  value: fundingFailureReasonLabel(failureReason),
                },
              ]
            : []),
        ]}
      />
      {hasFailureContext && cure?.status === "RUNNING" && cure.deadline && (
        <ServerDeadline
          label="Hạn bên mua khắc phục nộp tiền"
          closesAt={cure.deadline}
        />
      )}
      {hasFailureContext &&
        (cure?.status === "PAUSED" ||
          (failed && !cure && failureReason !== "INSUFFICIENT_BALANCE")) && (
          <Banner variant="info">
            Đang lỗi ngân hàng hoặc hệ thống — đồng hồ khắc phục tạm dừng, không tính vào hạn của bên mua.
          </Banner>
        )}
      {hasFailureContext && cure?.status === "BREACH_DECIDED" && (
        <Banner variant="danger">
          Đã quá hạn khắc phục: hệ thống tự động kết luận bên mua vi phạm nghĩa vụ nạp tiền (uy tín bên mua bị ảnh hưởng). Bên bán có quyền chấm dứt hợp đồng hoặc chờ thêm; nhân viên vận hành vẫn có thể thử khoá lại tiền đợt.
        </Banner>
      )}
      {failed && cure?.status !== "BREACH_DECIDED" && (
        <Banner variant="danger">
          Khoá tiền đợt chưa thành công sau các lần thử tự động. Nếu quá hạn khắc phục mà tiền đợt vẫn chưa khoá được, hệ thống tự động quy lỗi bên mua (không nạp tiền đúng hạn) và bên bán có quyền chấm dứt hợp đồng.
        </Banner>
      )}
      {failed && operator && (
        <div className="space-y-3">
          <p className="text-xs text-text-secondary">
            Thử khoá lại gửi yêu cầu tới ngân hàng và giữ nguyên thời hạn khắc phục còn lại nếu bên mua vẫn thiếu tiền (D117).
          </p>
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
          <Button
            className="w-full sm:w-auto"
            disabled={command.busy}
            onClick={() =>
              void command
                .run(null, (key) =>
                  retryMilestoneFunding(detail.contractId, m.milestoneId, key)
                )
                .then(
                  (ok) =>
                    ok &&
                    toast.add({
                      title: "Đã gửi lệnh khoá lại tiền đợt",
                      type: "success",
                    })
                )
            }
          >
            {command.busy ? "Đang gửi…" : "Thử khoá lại tiền đợt"}
          </Button>
        </div>
      )}
    </Panel>
  )
}

const steps = [
  "Bên bán phản đối",
  "Đơn vị giám định kiểm tra",
  "Trọng tài duyệt kết quả",
  "Tất toán đợt",
]

export function InspectionPendingPanel({
  detail,
  level2InspectorOrg,
}: {
  detail: MilestoneDetail
  level2InspectorOrg?: string | null
}) {
  const flag = detail.flag
  const breach = useMilestoneBreachCase(detail)
  const canRead = useAuthStore((state) => canReadMilestoneCase(state.roles))
  const resolved = breach.data?.status === "RESOLVED"
  const reinspection = resolved && breach.data?.contestStatus === "CONTESTED"
  const isLevel2 = reinspection && breach.data?.contestTier === "LEVEL_2"
  const decided = resolved && !reinspection
  const reported = !!breach.data?.computedResolution && !reinspection
  const title = decided
    ? "Đã có quyết định"
    : isLevel2
      ? contestTierBannerLabel("LEVEL_2", level2InspectorOrg)
      : reinspection
        ? "Đang giám định lại cấp 1.5"
        : reported
          ? "Chờ trọng tài duyệt"
          : "Đang giám định độc lập"
  return (
    <Panel
      title={title}
      description={
        flag
          ? `Báo ${issueTypeLabel[flag.issueType].toLowerCase()}, ${flag.contestedBy === "SYSTEM" ? "tự chuyển giám định vì bên bán không phản hồi" : "bên bán đã phản đối"} lúc ${vietnamTime(flag.contestedAt ?? flag.flaggedAt)}.`
          : undefined
      }
    >
      <Banner variant="info">
        {decided
          ? "Xem quyết định và hạn phản đối trong hồ sơ tranh chấp bên dưới."
          : isLevel2
            ? "Đã ghi nhận phản đối và gửi yêu cầu giám định cấp 2. Theo dõi tiến độ xử lý hồ sơ bên dưới."
            : reinspection
              ? "Đã ghi nhận phản đối. Đợt đang chờ kết quả giám định lại cấp 1.5."
              : "Tiền đợt vẫn được giữ. Trọng tài duyệt kết quả hệ thống tính từ báo cáo giám định Level 1.5."}
      </Banner>
      {isLevel2 && canRead && (
        <Level2StatusCard
          contractId={detail.contractId}
          milestoneId={detail.milestone.milestoneId}
          fallbackOrg={level2InspectorOrg}
          showPartyNote
        />
      )}
      {canRead &&
        !decided &&
        (breach.isLoading ? (
          <Skeleton className="h-40" />
        ) : (
          <Stepper orientation="vertical"
            steps={steps}
            currentStep={reported ? 3 : 2}
            currentBadgeLabel="Đang xử lý"
          />
        ))}
      <MilestoneDeltas
        committed={detail.milestone.committedQuantity}
        seller={detail.sellerDeclaration?.sellerDeclaredWeight}
        buyer={detail.buyerReceipt?.buyerReceivedWeight}
      />
    </Panel>
  )
}

export function SettlementResult({ detail }: { detail: MilestoneDetail }) {
  const s = detail.settlement
  if (!s)
    return (
      <Panel
        title="Đã tất toán"
        description="Hệ thống chưa trả về chi tiết tất toán. Tải lại sau ít phút."
      >
        <span />
      </Panel>
    )
  const d = detail.sellerDeclaration
  const r = detail.buyerReceipt
  return (
    <Panel
      title="Kết quả tất toán"
      description={`${settlementPathLabel[s.path]} · ${vietnamTime(s.settledAt)}`}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="rounded-md border border-border bg-page-bg p-4">
          <p className="text-sm text-text-secondary">Giải ngân cho bên bán</p>
          <MoneyDisplay
            amount={s.sellerAmount}
            sign={Number(s.sellerAmount) > 0 ? "positive" : "neutral"}
            emphasis="large"
          />
        </div>
        <div className="rounded-md border border-border bg-page-bg p-4">
          <p className="text-sm text-text-secondary">Hoàn về bên mua</p>
          <MoneyDisplay amount={s.buyerRefundAmount} emphasis="large" />
        </div>
      </div>
      <KeyValueList
        variant="plain"
        items={[
          ...(d
            ? [
                {
                  label: "Bên bán khai",
                  value: `${displayKg(d.sellerDeclaredWeight)} kg`,
                },
              ]
            : []),
          ...(r
            ? [
                {
                  label: "Bên mua cân",
                  value: `${displayKg(r.buyerReceivedWeight)} kg`,
                },
              ]
            : []),
          {
            label: "Khối lượng tính tiền",
            value:
              s.billableQuantityKg == null
                ? "Tính theo số tiền"
                : `${displayKg(s.billableQuantityKg, 4)} kg`,
          },
          {
            label: "Đơn giá",
            value: (
              <MoneyDisplay
                amount={detail.milestone.effectiveUnitPrice}
                unit="₫/kg"
                className="text-sm"
              />
            ),
          },
          ...(detail.milestone.batchAmount
            ? [
                {
                  label: "Tiền đã khoá của đợt",
                  value: (
                    <MoneyDisplay
                      amount={detail.milestone.batchAmount}
                      className="text-sm"
                    />
                  ),
                },
              ]
            : []),
        ]}
      />
    </Panel>
  )
}
