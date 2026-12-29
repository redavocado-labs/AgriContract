import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { MilestoneDetail } from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import { displayKg } from "../lib/milestone-consent"
import { canReadMilestoneCase } from "../lib/presentation"
import { ForceMajeureDecisionForm } from "./force-majeure-decision-form"
import { EvidenceGallery, Panel } from "./milestone-parts"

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

  const isContestedReview = Boolean(
    fm && fm.status === "UNDER_REVIEW" && fm.contestStatus === "CONTESTED"
  )
  // Per D127 / PR issue 819, check resolvedBy via getBreachCase(forceMajeureClaimId) for contested claims.
  const fmCase = useMilestoneBreachCase(
    detail,
    arbitrator && isContestedReview ? fm?.forceMajeureClaimId : null
  )

  const pendingReview =
    fm?.status === "REPORTED" ||
    fm?.status === "UNDER_REVIEW" ||
    (m.status === "FORCE_MAJEURE_PENDING_REVIEW" && fm?.status !== "RESOLVED")
  const isContestOpen = Boolean(
    fm && fm.status === "RESOLVED" && fm.contestStatus === "OPEN"
  )
  const isFinal = Boolean(fm && fm.status === "RESOLVED" && !isContestOpen)
  const sameArbitratorLocked = Boolean(
    arbitrator &&
      isContestedReview &&
      fmCase.data?.resolvedBy &&
      fmCase.data.resolvedBy === userId
  )

  if (!pendingReview && !fm) return null

  const remaining = fm?.remainingQuantityKg ?? 0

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

      {isContestedReview && (
        <Banner variant="info">Đang chờ Trọng tài khác xét lại.</Banner>
      )}
      {isContestOpen && fm && (
        <Banner variant={fm.decision === "APPROVED" ? "info" : "warning"}>
          {fm.decision === "APPROVED"
            ? remaining === 0
              ? "Quyết định hiện tại: Chấp nhận bất khả kháng (0 kg — hoàn tiền đợt cho bên mua)."
              : `Quyết định hiện tại: Chấp nhận bất khả kháng (Mức cam kết mới: ${displayKg(remaining)} kg).`
            : "Quyết định hiện tại: Bác yêu cầu bất khả kháng."}{" "}
          {fm.contestDeadline
            ? `Kết luận có hiệu lực sau ${vietnamTime(fm.contestDeadline)} nếu không ai phản đối.`
            : ""}
        </Banner>
      )}
      {isFinal && fm?.decision === "APPROVED" && remaining === 0 && (
        <Banner variant="info">
          Đợt kết thúc do bất khả kháng: hoàn tiền đợt cho bên mua, không bên
          nào bị phạt.
        </Banner>
      )}
      {isFinal && fm?.decision === "APPROVED" && remaining > 0 && (
        <Banner variant="info">
          Mức cam kết mới: {displayKg(remaining)} kg (miễn phạt phần thiếu).
        </Banner>
      )}
      {isFinal && fm?.decision === "REJECTED" && (
        <Banner variant="warning">
          Yêu cầu bất khả kháng bị bác; đợt tiếp tục theo hợp đồng. Hạn giao
          mới: {vietnamTime(m.effectiveDeliveryDeadline)}.
        </Banner>
      )}
      {isFinal && fm?.contestStatus === "CONTESTED" && (
        <Banner variant="info">
          Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài
          VIAC hoặc toà án.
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

      {arbitrator &&
        pendingReview &&
        (isContestedReview && fmCase.isPending ? (
          <SkeletonCard className="h-32" />
        ) : sameArbitratorLocked ? (
          <Banner variant="warning">
            Hồ sơ bị phản đối phải do Trọng tài khác xét lại.
          </Banner>
        ) : (
          <ForceMajeureDecisionForm
            detail={detail}
            forceMajeureClaimId={fm?.forceMajeureClaimId}
            remaining={remaining}
            isContestedReview={isContestedReview}
          />
        ))}
    </Panel>
  )
}
