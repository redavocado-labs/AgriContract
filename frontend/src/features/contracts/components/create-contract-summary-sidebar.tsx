import { Link } from "react-router-dom"
import { Button } from "@/shared/ui/button"
import { StickyFormSummary } from "@/shared/ui/sticky-form-summary"
import { formatOfferKg } from "./listing-picker"

export function CreateContractSummarySidebar({
  milestoneCount,
  totalQuantity,
  quantityAvailable,
  allowed,
  busy,
}: {
  milestoneCount: number
  totalQuantity: number
  quantityAvailable: number | null | undefined
  allowed: boolean
  busy: boolean
}) {
  return (
    <StickyFormSummary
      title="Tóm tắt đề nghị"
      items={[
        { label: "Số đợt giao", value: milestoneCount },
        { label: "Tổng khối lượng", value: formatOfferKg(totalQuantity || null) },
        {
          label: "Khả dụng",
          value: formatOfferKg(quantityAvailable),
        },
      ]}
      footer={
        <div className="space-y-3">
          <p className="text-xs text-text-secondary">
            Tổng giá trị và tiền cọc do máy chủ tính khi tạo đề nghị. Gửi đề
            nghị sẽ giữ số lượng trên nguồn hàng cho tới khi ký hoặc rút.
          </p>
          <Button type="submit" className="w-full" disabled={!allowed || busy}>
            {busy ? "Đang gửi…" : "Gửi đề nghị"}
          </Button>
          <Link
            to="/contracts"
            className="block text-center text-sm text-primary"
          >
            Huỷ
          </Link>
        </div>
      }
    />
  )
}
