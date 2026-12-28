import {
  breachReasonLabel,
  decisionSourceLabels,
} from "@/features/contracts"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { BreachCase, MilestoneDetail } from "../api/milestones"
import { displayKg } from "../lib/milestone-consent"
import { EvidenceGallery } from "./milestone-parts"

const disposition = {
  CONFORMING: "Đạt chất lượng",
  PARTIALLY_CONFORMING: "Đạt một phần",
  NON_CONFORMING: "Không đạt",
}
const partyLabel = { BUYER: "Bên mua", SELLER: "Bên bán" }

export function BreachCaseSummary({
  breach,
  detail,
}: {
  breach: BreachCase
  detail: MilestoneDetail
}) {
  const report = breach.computedResolution
  return (
    <>
      <KeyValueList
        variant="plain"
        items={[
          {
            label: "Lý do hồ sơ",
            value: breachReasonLabel(breach.breachReasonCode),
          },
          ...(breach.decisionSource
            ? [
                {
                  label: "Nguồn quyết định",
                  value: decisionSourceLabels[breach.decisionSource],
                },
              ]
            : []),
        ]}
      />
      {breach.breachReasonCode === "SHORTFALL" &&
        breach.requestedBy === "SYSTEM" && (
          <Banner variant="info">
            Hệ thống tự mở hồ sơ do giao thiếu vượt 5 % so với cam kết. Tiền
            theo số thực giao đã tất toán; nếu Trọng tài viên kết luận bên bán
            có lỗi, mức phạt chỉ tính trên giá trị phần thiếu.
          </Banner>
        )}
      {(breach.breachReasonCode === "LATE_DELIVERY" ||
        breach.breachReasonCode === "SIDE_SELLING" ||
        breach.breachReasonCode === "WRONGFUL_REJECTION") && (
        <Banner variant="info">
          Trọng tài của nền tảng chỉ kết luận bên có lỗi và ảnh hưởng uy tín. Yêu
          cầu bồi thường tiền cho các lỗi này thực hiện qua trọng tài thương mại
          (VIAC) hoặc toà án;
          hồ sơ trên nền tảng được giữ làm bằng chứng.
        </Banner>
      )}
      {breach.decisionSource === "SYSTEM" && breach.contestStatus === "OPEN" && (
        <Banner variant="warning">
          Quyết định do hệ thống tự kết luận (quá hạn). Bên bị quy lỗi có 2 ngày
          làm việc để phản đối nếu có lý do chính đáng.
        </Banner>
      )}
      {breach.breachReasonCode === "FAILURE_TO_RECEIVE" &&
        detail.sellerDeclaration && (
          <div className="space-y-2">
            <h3 className="text-sm font-medium">
              Ảnh cân và chứng từ giao hàng bên bán đã nộp
            </h3>
            <EvidenceGallery
              detail={detail}
              role="SELLER"
              fileIds={[
                detail.sellerDeclaration.sellerEvidenceFileId,
                detail.sellerDeclaration.deliveryCertificateFileId,
              ]}
            />
            {!detail.sellerDeclaration.deliveryCertificateFileId && (
              <p className="text-xs text-text-secondary">
                Bên bán chưa nộp chứng từ giao hàng (chỉ có ảnh phiếu cân).
              </p>
            )}
          </div>
        )}
      {report && (
        <KeyValueList
          variant="plain"
          items={[
            {
              label: "Mã báo cáo giám định",
              stackOnNarrow: false,
              value: (
                <span className="font-mono text-xs @sm:text-sm">
                  {report.inspectionReportId.slice(0, 8)}
                </span>
              ),
            },
            {
              label: "Khối lượng chấp nhận",
              value: (
                <span className="whitespace-nowrap">
                  {displayKg(report.acceptedQuantityKg)} kg
                </span>
              ),
            },
            ...(report.qualityDisposition
              ? [
                  {
                    label: "Chất lượng",
                    value: disposition[report.qualityDisposition],
                  },
                ]
              : []),
            {
              label: "Tiền bên bán nhận",
              stackOnNarrow: false,
              value: (
                <MoneyDisplay
                  className="text-sm @sm:text-base"
                  amount={report.sellerEntitlementAmount}
                />
              ),
            },
            {
              label: "Tiền bên mua được hoàn",
              stackOnNarrow: false,
              value: (
                <MoneyDisplay
                  className="text-sm @sm:text-base"
                  amount={report.buyerRefundAmount}
                />
              ),
            },
          ]}
        />
      )}
      {breach.resolvedAt && (
        <KeyValueList
          variant="plain"
          items={[
            {
              label: "Thời điểm quyết định",
              stackOnNarrow: false,
              value: vietnamTime(breach.resolvedAt),
            },
            {
              label:
                breach.breachReasonCode === "FORCE_MAJEURE"
                  ? "Bên được phản đối"
                  : "Bên bị quy lỗi",
              value:
                breach.breachReasonCode === "FORCE_MAJEURE"
                  ? detail.forceMajeure?.decision === "APPROVED"
                    ? "Bên mua"
                    : detail.forceMajeure?.decision === "REJECTED"
                      ? "Bên bán"
                      : "Không có"
                  : breach.finalBreachingRole
                    ? partyLabel[breach.finalBreachingRole]
                    : "Không có bên bị quy lỗi",
            },
          ]}
        />
      )}
    </>
  )
}
