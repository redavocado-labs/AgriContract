import { Level2StatusCard } from "@/features/level2-inspection"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { Stepper } from "@/shared/ui/stepper"
import type { MilestoneDetail } from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import { contestTierBannerLabel } from "../lib/contest"
import { canReadMilestoneCase, issueTypeLabel } from "../lib/presentation"
import { MilestoneDeltas } from "./delta-rows"
import { Panel } from "./milestone-parts"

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
              : "Tiền đợt vẫn được giữ. Trọng tài duyệt kết quả hệ thống tính từ báo cáo giám định cấp 1.5."}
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
          <SkeletonPanel className="h-40" />
        ) : (
          <Stepper
            orientation="vertical"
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
