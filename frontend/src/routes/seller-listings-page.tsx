import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { SellerListingsWorkbench } from "@/features/seller-catalog"

/** BF-02 steps 7, 8, 13: SELLER category proposal, product creation, listing management. */
export function SellerListingsPage() {
  return (
    <ContractsLayout
      title="Quản lý sản phẩm & nguồn hàng"
      crumbs={[{ label: "Nguồn hàng" }, { label: "Đăng bán" }]}
    >
      <SellerListingsWorkbench />
    </ContractsLayout>
  )
}
