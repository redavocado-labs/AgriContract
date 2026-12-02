import type { ReactNode } from "react"

import { TwoColumn } from "@/shared/layout"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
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
  onViewTerms,
  renderMilestones,
}: {
  contract: Contract
  milestoneCount: number
  totalQuantity: number
  unitPrice: string | null
  totalValue: number
  changed: boolean
  activationCheck: string | null
  onViewTerms: () => void
  renderMilestones: (contract: Contract) => ReactNode
}) {
  return (
    <TwoColumn
      aside={
        <div className="space-y-4">
          <KeyValueList
            items={[
              {
                label: "Số đợt giao",
                value: `${milestoneCount} đợt`,
              },
              {
                label: "Tổng khối lượng",
                value:
                  totalQuantity > 0
                    ? `${new Intl.NumberFormat("vi-VN").format(totalQuantity)} kg`
                    : "—",
              },
              {
                label: "Đơn giá",
                value: unitPrice ? `${formatDecimalVnd(unitPrice)} ₫/kg` : "—",
              },
              {
                label: "Tổng giá trị",
                value:
                  totalValue > 0
                    ? `${formatDecimalVnd(String(totalValue))} ₫`
                    : "—",
                tone: "primary",
              },
              {
                label: "Mã vân tay",
                value: contract.hash ? contract.hash.slice(0, 12) : "Chưa có",
              },
              ...((contract.status === "OFFERED" ||
                contract.status === "NEGOTIATING") &&
              contract.offerExpiresAt
                ? [
                    {
                      label: "Hạn hiệu lực đề nghị",
                      value: vietnamTime(contract.offerExpiresAt),
                    },
                  ]
                : []),
            ]}
          />
          <Button
            type="button"
            variant="outline"
            className="w-full"
            onClick={onViewTerms}
          >
            <span>Xem toàn bộ điều khoản</span>
          </Button>
        </div>
      }
    >
      <div className="space-y-5">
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
              : "Không tải được trạng thái mới từ máy chủ."}{" "}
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
    </TwoColumn>
  )
}
