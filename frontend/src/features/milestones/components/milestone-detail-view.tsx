import { Link, useNavigate } from "react-router-dom"
import {
  contractError,
  participantRole,
  RemedyDecisionDetails,
  useContract,
} from "@/features/contracts"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MilestoneTimeline } from "@/shared/ui/milestone-timeline"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import type { MilestoneDetail } from "../api/milestones"
import {
  EvidenceScanContext,
  useMilestoneDetail,
} from "../hooks/use-milestone"
import { displayKg } from "../lib/milestone-consent"
import {
  fundingLabel,
  milestoneTimeline,
} from "../lib/presentation"
import { BreachCasePanel } from "./breach-case-panel"
import { DisputeExitPanel } from "./dispute-exit-panel"
import {
  ForceMajeureClaimPanel,
  ForceMajeureReviewPanel,
} from "./force-majeure-panel"
import { MilestoneBadge, Panel } from "./milestone-parts"
import { OtherBreachPanel } from "./other-breach-panel"
import { OverdueBreachPanel } from "./overdue-breach-panel"
import {
  BuyerDecisionPanel,
  BuyerReceiptPanel,
  SellerCorrectionPanel,
  SellerRespondPanel,
  SellerWeighPanel,
} from "./party-actions"
import {
  FundingPanel,
  InspectionPendingPanel,
  SettlementResult,
  WaitingPanel,
} from "./status-panels"

type Viewer = "BUYER" | "SELLER" | "ARBITRATOR" | "OPERATOR" | null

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
  const viewer: Viewer =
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
    failure && (!detail.data || (party && !contract.data) ||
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
            ? [<MilestoneBadge key="status" status={detail.data.milestone.status} />]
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
              <Skeleton className="h-48" />
              <Skeleton className="h-64" />
            </>
          }
        >
          <div role="status" aria-label="Đang tải đợt giao">
            <Skeleton className="h-96" />
          </div>
        </TwoColumn>
      ) : blockingFailure ? (
        <MilestoneFailure error={failure} retry={retry} />
      ) : (
        detail.data && (
          <TwoColumn
            aside={
              <>
                <Summary detail={detail.data} />
                <Panel title="Tiến trình đợt giao">
                  <MilestoneTimeline nodes={milestoneTimeline(detail.data)} />
                </Panel>
              </>
            }
          >
            <div className="min-w-0 space-y-5">
              {failure && (
                <Banner variant="warning" actionLabel="Tải lại đợt giao" onAction={retry}>
                  Chưa tải được trạng thái mới. {contractError(failure)}
                </Banner>
              )}
              <EvidenceScanContext.Provider value={detail.evidenceScan}>
                <Action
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

function Summary({ detail }: { detail: MilestoneDetail }) {
  const m = detail.milestone
  return (
    <Panel title="Thông tin đợt">
      <KeyValueList
        variant="plain"
        items={[
          {
            label: "Khối lượng cam kết",
            value: (
              <span className="font-mono">
                {displayKg(m.committedQuantity)} kg
              </span>
            ),
          },
          {
            label: "Đơn giá",
            value: (
              <MoneyDisplay
                amount={m.effectiveUnitPrice}
                unit="₫/kg"
                className="text-sm"
              />
            ),
          },
          {
            label: "Tiền đợt",
            value: m.batchAmount ? (
              <MoneyDisplay amount={m.batchAmount} className="text-sm" />
            ) : (
              "Chưa chốt"
            ),
          },
          { label: "Khoá tiền", value: fundingLabel[m.fundingStatus] },
          {
            label: "Ngày giao dự kiến",
            value: vietnamTime(m.expectedDeliveryDate),
          },
          {
            label: "Hạn giao cuối",
            value: vietnamTime(m.effectiveDeliveryDeadline),
          },
        ]}
      />
    </Panel>
  )
}

function Action({
  detail,
  viewer,
  active,
  hash,
  inspectionPending,
}: {
  detail: MilestoneDetail
  viewer: Viewer
  active: boolean
  hash: string | null
  inspectionPending: boolean
}) {
  const navigate = useNavigate()
  const party = viewer === "BUYER" || viewer === "SELLER"
  const acting = party && active
  const m = detail.milestone
  const body = (() => {
    switch (m.status) {
      case "CREATED":
        return <FundingPanel detail={detail} operator={viewer === "OPERATOR"} />
      case "IN_PROGRESS":
        return acting && viewer === "SELLER" ? (
          <SellerWeighPanel detail={detail} />
        ) : (
          <WaitingPanel
            detail={detail}
            title="Bên bán đang chuẩn bị hàng"
            text={`Tiền đợt đã khoá. Bên bán cân và giao hàng trước hạn ${vietnamTime(m.effectiveDeliveryDeadline)}.`}
          />
        )
      case "SELLER_WEIGHED":
        if (acting && viewer === "SELLER")
          return <SellerCorrectionPanel detail={detail} />
        if (acting && viewer === "BUYER")
          return <BuyerReceiptPanel detail={detail} />
        return (
          <WaitingPanel
            detail={detail}
            title="Hàng đang được vận chuyển"
            text="Bên bán đã cân. Bên mua cân lại khi nhận hàng."
          />
        )
      case "BUYER_RECEIVED":
        return acting && viewer === "BUYER" ? (
          <BuyerDecisionPanel
            detail={detail}
            inspectionPending={inspectionPending}
          />
        ) : (
          <WaitingPanel
            detail={detail}
            title="Chờ bên mua xác nhận"
            text="Bên mua đã cân nhận hàng. Hết hạn mà bên mua không thao tác, hệ thống tự xác nhận theo số đã ghi nhận."
            deadline={
              detail.buyerReceipt
                ? {
                    label: "Hạn bên mua xác nhận",
                    closesAt: detail.buyerReceipt.confirmWindowClosesAt,
                  }
                : undefined
            }
          />
        )
      case "AWAITING_SELLER_RESPONSE":
        return acting && viewer === "SELLER" ? (
          <SellerRespondPanel detail={detail} />
        ) : (
          <WaitingPanel
            detail={detail}
            title="Chờ bên bán phản hồi"
            text={
              detail.flag?.issueType === "QUALITY"
                ? "Bên mua đã báo sai chất lượng. Nếu bên bán không phản hồi, đợt tự chuyển sang giám định độc lập."
                : "Bên mua đã báo thiếu khối lượng. Nếu bên bán không phản hồi, đợt tất toán theo số bên mua cân."
            }
            deadline={
              detail.flag
                ? {
                    label: "Hạn bên bán phản hồi",
                    closesAt: detail.flag.sellerResponseWindowClosesAt,
                  }
                : undefined
            }
          />
        )
      case "CONTESTED":
        return (
          <>
            <InspectionPendingPanel detail={detail} />
            {viewer === "ARBITRATOR" && detail.breachCaseId && (
              <Button
                variant="outline"
                className="w-full sm:w-auto"
                onClick={() =>
                  navigate(
                    `/disputes/${encodeURIComponent(detail.breachCaseId!)}?contractId=${encodeURIComponent(detail.contractId)}`
                  )
                }
              >
                Mở hồ sơ tranh chấp
              </Button>
            )}
          </>
        )
      case "FORCE_MAJEURE_PENDING_REVIEW":
        return (
          <WaitingPanel
            detail={detail}
            title="Chờ xét bất khả kháng"
            text="Bên bán đã báo sự kiện bất khả kháng. Trọng tài đang xem xét bằng chứng; tiền đợt vẫn được giữ."
          />
        )
      case "SETTLED":
        return <SettlementResult detail={detail} />
    }
  })()
  return (
    <>
      {body}
      {detail.remedyDecision && (
        <RemedyDecisionDetails decision={detail.remedyDecision} />
      )}
      {viewer === "OPERATOR" && (
        <Link
          className="text-sm text-primary underline"
          to={`/operations/remedy?contractId=${encodeURIComponent(detail.contractId)}`}
        >
          Gửi lại lệnh tiền lỗi
        </Link>
      )}
      {party && detail.breachCaseId && (
        <BreachCasePanel detail={detail} role={viewer} canAct={acting} />
      )}
      {party && acting && detail.disputeExit && (
        <DisputeExitPanel detail={detail} hash={hash} role={viewer} />
      )}
    </>
  )
}
