import { useState } from "react"
import { contractError, type ParticipantRole } from "@/features/contracts"
import { Level2StatusCard } from "@/features/level2-inspection"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SkeletonCard } from "@/shared/ui/skeleton"
import type { BreachCase, MilestoneDetail } from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import {
  contestAction,
  contestTierBannerLabel,
  usesInspectionContest,
} from "../lib/contest"
import { breachStatusLabel } from "../lib/presentation"
import { BreachCaseSummary } from "./breach-case-summary"
import { BreachContestForm } from "./breach-contest-form"
import { Panel, ServerDeadline } from "./milestone-parts"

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
  if (query.isPending) return <SkeletonCard className="h-36" />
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
  const isHeldByFm = Boolean(
    fmNotFinal && fm?.heldBreachCaseId === breach.breachCaseId
  )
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
      <BreachCaseSummary breach={breach} detail={detail} />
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
                ? "Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài thương mại (VIAC) hoặc toà án."
                : "Đã gửi phản đối. Hồ sơ đang chờ Trọng tài viên khác xem xét và kết luận lần hai."}
            </Banner>
          )}
        </div>
      )}
      {action &&
        (action !== "contest" ||
          expiredDeadline !== breach.contestDeadline) && (
          <BreachContestForm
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
