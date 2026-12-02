import { Link, useNavigate } from "react-router-dom"
import { RemedyDecisionDetails } from "@/features/contracts"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import type { MilestoneDetail } from "../api/milestones"
import { BreachCasePanel } from "./breach-case-panel"
import { DisputeExitPanel } from "./dispute-exit-panel"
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

export type MilestoneViewer =
  | "BUYER"
  | "SELLER"
  | "ARBITRATOR"
  | "OPERATOR"
  | null

export function MilestoneActionSection({
  detail,
  viewer,
  active,
  hash,
  inspectionPending,
}: {
  detail: MilestoneDetail
  viewer: MilestoneViewer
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
