import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { SellerPlotsWorkbench } from "@/features/seller-catalog"

/** BF-02 steps 1–4, 6b: SELLER KML import, manual GPS pin, plot verification status. */
export function SellerPlotsPage() {
  return (
    <ContractsLayout
      title="Quản lý lô đất"
      crumbs={[{ label: "Nguồn hàng" }, { label: "Lô đất" }]}
    >
      <SellerPlotsWorkbench />
    </ContractsLayout>
  )
}
