import { Banner } from "@/shared/ui/banner"
import { Level2StatusCard } from "@/features/level2-inspection"
import type { BreachCase } from "@/features/milestones"

export function DisputeContestBanner({
  breachCase,
  isInspectionDispute,
  sameArbitratorLocked,
}: {
  breachCase: BreachCase
  isInspectionDispute: boolean
  sameArbitratorLocked: boolean
}) {
  if (breachCase.contestStatus !== "CONTESTED") return null

  return (
    <div className="space-y-3">
      {isInspectionDispute ? (
        <>
          <Banner variant="info">
            {breachCase.contestTier === "LEVEL_2"
              ? "Tranh chấp đang giám định cấp 2 theo lựa chọn của bên phản đối."
              : "Đang giám định lại cấp 1.5 theo lựa chọn của bên phản đối."}
          </Banner>
          {breachCase.contestTier === "LEVEL_2" && breachCase.milestoneId && (
            <Level2StatusCard
              contractId={breachCase.contractId}
              milestoneId={breachCase.milestoneId}
              showPartyNote={false}
            />
          )}
        </>
      ) : breachCase.status === "RESOLVED" ? (
        <Banner variant="info">
          Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài thương mại (VIAC) hoặc toà án.
        </Banner>
      ) : sameArbitratorLocked ? (
        <Banner variant="warning">
          Bạn đã ra quyết định lần đầu cho hồ sơ này nên không thể phán quyết lại lần hai (cần Trọng tài viên khác xử lý).
        </Banner>
      ) : (
        <Banner variant="info">
          Hồ sơ đã bị phản đối, đang chờ Trọng tài viên kết luận lần hai (kết luận lần 2 là quyết định cuối cùng).
        </Banner>
      )}
    </div>
  )
}
