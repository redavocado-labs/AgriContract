import { useQuery } from "@tanstack/react-query"
import { useAuthStore } from "@/shared/auth/auth-store"
import { getMilestoneDetail, type BreachCase } from "@/features/milestones"
import { ArbitratorResolutionForm } from "./arbitrator-resolution-form"
import { DisputeContestBanner } from "./dispute-contest-banner"
import {
  DisputeResolutionEvidence,
  DisputeSummaryHeader,
} from "./dispute-summary-evidence"

/**
 * D81: the Arbitrator approves the result computed from the confirmed Level 1.5
 * report. No figure is editable; the request equals computedResolution.
 */
export function ResolutionReview({
  breachCase,
  onApproved,
}: {
  breachCase: BreachCase
  onApproved?: () => void
}) {
  const currentUserId = useAuthStore((s) => s.userId)
  const resolution = breachCase.computedResolution
  const milestone = useQuery({
    queryKey: [
      "milestone-arbitration",
      breachCase.contractId,
      breachCase.milestoneId,
    ],
    queryFn: ({ signal }) =>
      getMilestoneDetail(
        breachCase.contractId,
        breachCase.milestoneId!,
        signal
      ),
    enabled: !!breachCase.milestoneId,
    retry: false,
  })
  const d = milestone.data
  const isInspectionDispute =
    Boolean(resolution) ||
    Boolean(d?.flag) ||
    Boolean(breachCase.contestTier) ||
    breachCase.decisionSource === "INSPECTOR_L1_5" ||
    breachCase.decisionSource === "INSPECTOR_L2"
  const sameArbitratorLocked =
    !isInspectionDispute &&
    breachCase.contestStatus === "CONTESTED" &&
    breachCase.decisionSource !== "SYSTEM" &&
    Boolean(breachCase.resolvedBy) &&
    breachCase.resolvedBy === currentUserId
  const directArbitrable =
    !isInspectionDispute &&
    breachCase.status !== "RESOLVED" &&
    d != null &&
    !sameArbitratorLocked

  return (
    <div className="space-y-5">
      <DisputeSummaryHeader
        breachCase={breachCase}
        milestoneIndex={d?.milestone.milestoneIndex}
      />
      <DisputeContestBanner
        breachCase={breachCase}
        isInspectionDispute={isInspectionDispute}
        sameArbitratorLocked={sameArbitratorLocked}
      />
      <DisputeResolutionEvidence
        breachCase={breachCase}
        isInspectionDispute={isInspectionDispute}
        directArbitrable={directArbitrable}
        sameArbitratorLocked={sameArbitratorLocked}
        milestone={d}
        milestonePending={milestone.isPending}
      />
      <ArbitratorResolutionForm
        breachCase={breachCase}
        directArbitrable={directArbitrable}
        onApproved={onApproved}
      />
    </div>
  )
}
