import {
  contractError,
  participantRole,
  useContract,
} from "@/features/contracts"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { PageHeader } from "@/shared/ui/page-header"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import {
  EvidenceScanContext,
  useMilestoneDetail,
} from "../hooks/use-milestone"
import {
  ForceMajeureClaimPanel,
  ForceMajeureReviewPanel,
} from "./force-majeure-panel"
import {
  MilestoneActionSection,
  type MilestoneViewer,
} from "./milestone-action-section"
import { MilestoneDetailAside } from "./milestone-detail-aside"
import { MilestoneBadge } from "./milestone-parts"
import { OtherBreachPanel } from "./other-breach-panel"
import { OverdueBreachPanel } from "./overdue-breach-panel"

export function MilestoneDetailView({
  contractId,
  milestoneId,
}: {
  contractId: string
  milestoneId: string
}) {
  const { roles, userId } = useAuthStore()
  const party = roles.includes("BUYER") || roles.includes("SELLER")
  const contract = useContract(party ? contractId : "")
  const detail = useMilestoneDetail(contractId, milestoneId)
  const viewer: MilestoneViewer =
    party && contract.data
      ? participantRole(contract.data, userId ?? "", roles)
      : roles.includes("ARBITRATOR")
        ? "ARBITRATOR"
        : roles.includes("OPERATOR")
          ? "OPERATOR"
          : null
  const index = detail.data?.milestone.milestoneIndex
  const crumbs = [
    ...(party
      ? [{ label: "Hợp đồng", to: "/contracts" }]
      : roles.includes("ARBITRATOR")
        ? [{ label: "Tranh chấp", to: "/disputes" }]
        : []),
    ...(party
      ? [
          {
            label: `HĐ ${contractId.slice(0, 8)}`,
            to: `/contracts/${encodeURIComponent(contractId)}`,
            mono: true,
          },
        ]
      : [{ label: `HĐ ${contractId.slice(0, 8)}`, mono: true }]),
    { label: index ? `Đợt ${index}` : "Đợt giao" },
  ]
  const loading = detail.isPending || (party && contract.isPending)
  const failure = detail.error ?? (party ? contract.error : null)
  const blockingFailure =
    failure &&
    (!detail.data ||
      (party && !contract.data) ||
      [401, 403, 404].includes(parseApiError(failure).status))
  const retry = () =>
    void Promise.all([detail.refetch(), party && contract.refetch()])
  return (
    <div className="space-y-6">
      <PageHeader
        title={index ? `Đợt giao ${index}` : "Đợt giao"}
        crumbs={crumbs}
        badges={
          detail.data
            ? [
                <MilestoneBadge
                  key="status"
                  status={detail.data.milestone.status}
                />,
              ]
            : undefined
        }
        action={
          detail.data && !blockingFailure ? (
            <Button
              variant="outline"
              disabled={detail.isFetching}
              onClick={() => void detail.refetch()}
            >
              <span>Tải lại trạng thái</span>
            </Button>
          ) : undefined
        }
      />
      {loading ? (
        <TwoColumn
          aside={
            <>
              <SkeletonPanel className="h-48" />
              <SkeletonPanel className="h-64" />
            </>
          }
        >
          <div role="status" aria-label="Đang tải đợt giao">
            <SkeletonPanel className="h-96" />
          </div>
        </TwoColumn>
      ) : blockingFailure ? (
        <MilestoneFailure error={failure} retry={retry} />
      ) : (
        detail.data && (
          <TwoColumn aside={<MilestoneDetailAside detail={detail.data} />}>
            <div className="min-w-0 space-y-5">
              {failure && (
                <Banner
                  variant="warning"
                  actionLabel="Tải lại đợt giao"
                  onAction={retry}
                >
                  Chưa tải được trạng thái mới. {contractError(failure)}
                </Banner>
              )}
              <EvidenceScanContext.Provider value={detail.evidenceScan}>
                <MilestoneActionSection
                  detail={detail.data}
                  viewer={viewer}
                  active={contract.data?.status === "ACTIVE"}
                  hash={contract.data?.hash ?? null}
                  inspectionPending={
                    contract.data?.terms.inspectionTerms != null &&
                    typeof contract.data.terms.inspectionTerms === "object" &&
                    "requirement" in contract.data.terms.inspectionTerms &&
                    contract.data.terms.inspectionTerms.requirement ===
                      "MANDATORY_BEFORE_SETTLEMENT"
                  }
                />
                {detail.data.forceMajeure?.heldBreachCaseId ? (
                  <Banner variant="warning">
                    Kết luận vi phạm đang tạm giữ chờ xét bất khả kháng.
                  </Banner>
                ) : null}
                {viewer === "SELLER" ? (
                  <ForceMajeureClaimPanel detail={detail.data} />
                ) : null}
                <ForceMajeureReviewPanel
                  detail={detail.data}
                  arbitrator={viewer === "ARBITRATOR"}
                />
                {viewer === "BUYER" || viewer === "SELLER" ? (
                  <>
                    <OverdueBreachPanel detail={detail.data} role={viewer} />
                    <OtherBreachPanel detail={detail.data} role={viewer} />
                  </>
                ) : null}
              </EvidenceScanContext.Provider>
            </div>
          </TwoColumn>
        )
      )}
    </div>
  )
}

function MilestoneFailure({
  error,
  retry,
}: {
  error: unknown
  retry: () => void
}) {
  const { status } = parseApiError(error)
  if (status === 403)
    return (
      <EmptyState
        icon="lock"
        title="Bạn không có quyền xem đợt giao này"
        description="Chỉ hai bên của hợp đồng và bộ phận vận hành, trọng tài mới xem được đợt giao."
      />
    )
  if (status === 404)
    return (
      <EmptyState
        icon="search_off"
        title="Không tìm thấy đợt giao"
        description="Đợt giao không thuộc hợp đồng này hoặc đường dẫn đã cũ."
      />
    )
  return (
    <EmptyState
      variant="error"
      title="Chưa tải được đợt giao"
      description={contractError(error)}
      actionLabel="Thử lại"
      onAction={retry}
    />
  )
}
