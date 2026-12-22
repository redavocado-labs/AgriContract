import { Link } from "react-router-dom"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { breachReasonLabel, decisionSourceLabels } from "@/features/contracts"
import {
  breachStatusLabel,
  breachStatusVariant,
  displayKg,
  EvidenceGallery,
  getMilestoneDetail,
  issueTypeLabel,
  MilestoneDeltas,
  type BreachCase,
} from "@/features/milestones"

export type ArbitrationMilestoneDetail = Awaited<
  ReturnType<typeof getMilestoneDetail>
>

const dispositionLabel = {
  CONFORMING: "Đạt chất lượng",
  PARTIALLY_CONFORMING: "Đạt một phần",
  NON_CONFORMING: "Không đạt",
} as const

const roleLabel = { BUYER: "Bên mua", SELLER: "Bên bán" } as const

const requestedByLabel = {
  BUYER: "Bên mua",
  SELLER: "Bên bán",
  SYSTEM: "Hệ thống tự động mở",
} as const

export function DisputeSummaryHeader({
  breachCase,
  milestoneIndex,
}: {
  breachCase: BreachCase
  milestoneIndex?: number
}) {
  const resolution = breachCase.computedResolution

  return (
    <>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <h2 className="text-lg">
            {resolution
              ? issueTypeLabel[resolution.issueType]
              : breachReasonLabel(breachCase.breachReasonCode)}
            {milestoneIndex !== undefined && ` · Đợt ${milestoneIndex}`}
          </h2>
          <p className="text-sm text-text-secondary">
            Hợp đồng{" "}
            <span className="font-mono text-text-primary">
              {breachCase.contractId.slice(0, 8)}
            </span>
            {" · "}mở lúc {vietnamTime(breachCase.reportedAt)}
          </p>
        </div>
        <StatusBadge variant={breachStatusVariant[breachCase.status]}>
          {breachStatusLabel[breachCase.status]}
        </StatusBadge>
      </div>
      <KeyValueList
        items={[
          {
            label: "Lý do vi phạm",
            value: breachReasonLabel(breachCase.breachReasonCode),
          },
          {
            label: "Khởi tạo bởi",
            value: requestedByLabel[breachCase.requestedBy],
          },
          ...(breachCase.decisionSource
            ? [
                {
                  label: "Nguồn quyết định",
                  value: decisionSourceLabels[breachCase.decisionSource],
                },
              ]
            : []),
        ]}
      />
      {breachCase.breachReasonCode === "SHORTFALL" &&
        breachCase.requestedBy === "SYSTEM" && (
          <Banner variant="info">
            Đợt giao đã tất toán tiền theo số thực giao. Hồ sơ tự mở do giao thiếu vượt 5 % so với cam kết; nếu kết luận bên bán có lỗi, mức phạt chỉ tính trên giá trị phần thiếu (trừ vào cọc bên bán).
          </Banner>
        )}
      {breachCase.breachReasonCode === "FAILURE_TO_RECEIVE" &&
        !breachCase.decisionSource && (
          <Banner variant="info">
            Bên bán báo bên mua không nhận hàng nhưng chưa nộp chứng từ giao hàng (chỉ có phiếu cân). Trọng tài viên xem xét bằng chứng bổ sung trước khi kết luận.
          </Banner>
        )}
      {(breachCase.breachReasonCode === "LATE_DELIVERY" ||
        breachCase.breachReasonCode === "SIDE_SELLING" ||
        breachCase.breachReasonCode === "WRONGFUL_REJECTION") && (
        <Banner variant="info">
          Trọng tài của nền tảng chỉ kết luận bên có lỗi và ảnh hưởng uy tín. Yêu cầu bồi thường tiền cho các lỗi này thực hiện qua trọng tài thương mại (VIAC) hoặc toà án; hồ sơ trên nền tảng được giữ làm bằng chứng.
        </Banner>
      )}
    </>
  )
}

export function DisputeResolutionEvidence({
  breachCase,
  isInspectionDispute,
  directArbitrable,
  sameArbitratorLocked,
  milestone,
  milestonePending,
}: {
  breachCase: BreachCase
  isInspectionDispute: boolean
  directArbitrable: boolean
  sameArbitratorLocked: boolean
  milestone?: ArbitrationMilestoneDetail
  milestonePending: boolean
}) {
  const resolution = breachCase.computedResolution

  return (
    <>
      {!resolution ? (
        !isInspectionDispute || directArbitrable || sameArbitratorLocked ? null : (
          <Banner variant="info">
            Chưa có báo cáo giám định được xác nhận. Kết quả sẽ hiện ở đây khi đơn
            vị giám định gửi báo cáo.
          </Banner>
        )
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="rounded-md border border-border bg-page-bg p-4">
              <p className="text-sm text-text-secondary">
                Giải ngân cho bên bán
              </p>
              <MoneyDisplay
                amount={resolution.sellerEntitlementAmount}
                sign={
                  Number(resolution.sellerEntitlementAmount) > 0
                    ? "positive"
                    : "neutral"
                }
                emphasis="large"
              />
            </div>
            <div className="rounded-md border border-border bg-page-bg p-4">
              <p className="text-sm text-text-secondary">Hoàn về bên mua</p>
              <MoneyDisplay
                amount={resolution.buyerRefundAmount}
                emphasis="large"
              />
            </div>
          </div>
          <KeyValueList
            items={[
              {
                label: "Khối lượng giám định chấp nhận",
                value: (
                  <span className="font-mono">
                    {displayKg(resolution.acceptedQuantityKg)} kg
                  </span>
                ),
              },
              ...(resolution.qualityDisposition
                ? [
                    {
                      label: "Kết luận chất lượng",
                      value: dispositionLabel[resolution.qualityDisposition],
                    },
                  ]
                : []),
              {
                label: "Bên được kết quả ủng hộ",
                value: roleLabel[resolution.prevailingRole],
              },
              {
                label: "Phí giám định",
                value: `${roleLabel[resolution.prevailingRole === "BUYER" ? "SELLER" : "BUYER"]} chịu`,
              },
              {
                label: "Lỗi vi phạm",
                value: resolution.finalBreachingRole
                  ? "Bên bán vi phạm"
                  : "Không bên nào vi phạm",
              },
            ]}
          />
          {resolution.finalBreachingRole && (
            <Banner variant="warning">
              Kết quả có lỗi của bên bán: sau khi duyệt, bên bán có 2 ngày làm
              việc để khiếu nại trước khi chế tài được áp dụng.
            </Banner>
          )}
        </>
      )}

      {milestonePending && breachCase.milestoneId ? (
        <Skeleton className="h-32" />
      ) : milestone ? (
        <div className="space-y-4">
          <MilestoneDeltas
            committed={milestone.milestone.committedQuantity}
            seller={milestone.sellerDeclaration?.sellerDeclaredWeight}
            buyer={milestone.buyerReceipt?.buyerReceivedWeight}
          />
          <div className="grid gap-4 md:grid-cols-2">
            <div className="space-y-2">
              <h3 className="text-sm font-medium">Ảnh bên bán</h3>
              <EvidenceGallery detail={milestone} role="SELLER" />
            </div>
            <div className="space-y-2">
              <h3 className="text-sm font-medium">Ảnh bên mua</h3>
              <EvidenceGallery detail={milestone} role="BUYER" />
            </div>
          </div>
          <Link
            to={`/contracts/${encodeURIComponent(breachCase.contractId)}/milestones/${encodeURIComponent(milestone.milestone.milestoneId)}`}
            className="inline-block text-sm text-primary hover:underline"
          >
            Xem chi tiết đợt giao
          </Link>
        </div>
      ) : null}
    </>
  )
}
