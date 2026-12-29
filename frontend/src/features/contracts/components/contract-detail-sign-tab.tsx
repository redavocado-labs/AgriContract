import { useState } from "react"
import { TwoColumn } from "@/shared/layout"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import type { Contract } from "../types/contract"
import { NegotiationForm } from "./negotiation-form"
import { SigningPanel } from "./signing-panel"

export function ContractDetailSignTab({
  contract,
  milestoneCount,
  totalQuantity,
  unitPrice,
  totalValue,
  canNegotiate,
  onViewTerms,
}: {
  contract: Contract
  milestoneCount: number
  totalQuantity: number
  unitPrice: string | null
  totalValue: number
  canNegotiate: boolean
  onViewTerms: () => void
}) {
  const [termsChangedNotice, setTermsChangedNotice] = useState<string | null>(
    null
  )
  return (
    <TwoColumn
      stickyAside
      aside={
        <div className="space-y-4">
          <div className="space-y-2">
            <h3 className="text-h3 font-bold text-text-primary">
              Tóm tắt điều khoản sắp ký
            </h3>
            <KeyValueList
              items={[
                {
                  stackOnNarrow: false,
                  label: "Số đợt giao",
                  value: `${milestoneCount} đợt`,
                },
                {
                  stackOnNarrow: false,
                  label: "Tổng khối lượng",
                  value:
                    totalQuantity > 0
                      ? `${new Intl.NumberFormat("vi-VN").format(totalQuantity)} kg`
                      : "—",
                },
                {
                  stackOnNarrow: false,
                  label: "Đơn giá chốt",
                  value: unitPrice ? `${formatDecimalVnd(unitPrice)} ₫/kg` : "—",
                  tone: "primary",
                },
                {
                  stackOnNarrow: false,
                  label: "Tổng giá trị",
                  value:
                    totalValue > 0
                      ? `${formatDecimalVnd(String(totalValue))} ₫`
                      : "—",
                  tone: "primary",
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
          </div>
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
      <div id="signing-panel" className="space-y-6">
        {canNegotiate ? (
          <Banner variant="warning">
            Điều khoản đang đàm phán, chưa có hiệu lực.
          </Banner>
        ) : null}
        {termsChangedNotice ? (
          <Banner
            role="alert"
            variant="warning"
            actionLabel="Đóng"
            onAction={() => setTermsChangedNotice(null)}
          >
            {termsChangedNotice}
          </Banner>
        ) : null}
        <SigningPanel
          key={`sign-${contract.hash}`}
          contract={contract}
          onTermsChanged={setTermsChangedNotice}
          onAcceptConsent={() => setTermsChangedNotice(null)}
        />
        {contract.signedBy?.length ? null : (
          <NegotiationForm key={`terms-${contract.hash}`} contract={contract} />
        )}
      </div>
    </TwoColumn>
  )
}
