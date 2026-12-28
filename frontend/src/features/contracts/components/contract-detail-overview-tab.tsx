import type { ReactNode } from "react"

import { formatDecimalVnd, formatQuantityKg } from "@/shared/lib/decimal-display"
import { vietnamDateTimeShort, vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { FactGrid } from "@/shared/ui/fact-grid"
import type { Contract } from "../types/contract"
import { activationMessage } from "../types/presentation"
import { ActivationRecoveryPanel } from "./activation-recovery-panel"
import { RemedyDecisionDetails } from "./remedy-decision"

export function ContractDetailOverviewTab({
  contract,
  milestoneCount,
  totalQuantity,
  unitPrice,
  totalValue,
  changed,
  activationCheck,
  renderMilestones,
}: {
  contract: Contract
  milestoneCount: number
  totalQuantity: number
  unitPrice: string | null
  totalValue: number
  changed: boolean
  activationCheck: string | null
  renderMilestones: (contract: Contract) => ReactNode
}) {
  const lastDeadline = contract.milestones
    .map((m) => m.effectiveDeliveryDeadline)
    .filter(Boolean)
    .sort()
    .at(-1)
  return (
      <div className="space-y-5">
        <FactGrid
          aria-label="Thông số chính"
          emphasis="large"
          items={[
            {
              label: "Tổng giá trị",
              value:
                totalValue > 0
                  ? `${formatDecimalVnd(String(totalValue))} ₫`
                  : "—",
              tone: "primary",
              wide: "phone",
            },
            {
              label: "Đơn giá",
              value: unitPrice ? `${formatDecimalVnd(unitPrice)} ₫/kg` : "—",
            },
            {
              label: "Tổng khối lượng",
              value: totalQuantity > 0 ? formatQuantityKg(totalQuantity) : "—",
              note: `${milestoneCount} đợt giao`,
            },
            contract.offerExpiresAt &&
            (contract.status === "OFFERED" || contract.status === "NEGOTIATING")
              ? {
                  label: "Hạn hiệu lực đề nghị",
                  value: vietnamDateTimeShort(contract.offerExpiresAt),
                }
              : {
                  label: "Hạn giao cuối",
                  value: lastDeadline ? vietnamTime(lastDeadline) : "—",
                },
          ]}
        />
        {changed ? (
          <Banner variant="warning">
            Điều khoản vừa thay đổi. Hãy đọc lại nội dung và mã vân tay mới; bản
            đề xuất và xác nhận cũ đã được bỏ.
          </Banner>
        ) : null}

        {contract.terminalDecision ? (
          <>
            <Banner
              variant={
                contract.terminalDecision.moneyCleared ? "success" : "info"
              }
            >
              {contract.terminalDecision.moneyCleared
                ? contract.terminalDecision.targetStatus === "SETTLED"
                  ? "Đã hoàn tất"
                  : "Đã chấm dứt hợp đồng"
                : "Đang chờ trả cọc/tiền về"}
            </Banner>
            <RemedyDecisionDetails
              decision={contract.terminalDecision.remedyDecision}
              title="Quyết định tiền cuối hợp đồng"
            />
          </>
        ) : (
          <Banner
            variant={
              contract.status === "ACTIVE" || contract.status === "SETTLED"
                ? "success"
                : "info"
            }
          >
            {contract.status === "SETTLED"
              ? "Đã hoàn tất"
              : activationMessage(contract.status)}
          </Banner>
        )}

        {activationCheck === "pending" ? (
          <p role="status" className="text-caption text-text-secondary">
            Tự kiểm tra trạng thái mỗi 5 giây, tối đa 2 phút.
          </p>
        ) : null}

        {activationCheck === "timed-out" || activationCheck === "interrupted" ? (
          <Banner variant="warning" role="status">
            {activationCheck === "timed-out"
              ? "Đã hết thời gian kiểm tra tự động."
              : "Chưa tải được trạng thái mới."}{" "}
            Chưa có xác nhận kích hoạt. Dùng “Tải lại trạng thái” để kiểm tra.
          </Banner>
        ) : null}

        {contract.generation === "legacy" ? (
          <Banner variant="info">
            Hợp đồng theo định dạng cũ — chỉ xem thông tin, không đàm phán hoặc
            ký theo quy trình mới.
          </Banner>
        ) : null}

        {renderMilestones(contract)}
        <ActivationRecoveryPanel contract={contract} />
      </div>
  )
}
