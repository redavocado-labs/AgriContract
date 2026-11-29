import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { KycReviewWorkbench } from "@/features/kyc"

/** BF-01 steps 9, 10, 13: OPERATOR KYC queue, detail view, approve/reject. */
export function OperatorKycPage() {
  return (
    <ContractsLayout
      title="Duyệt hồ sơ KYC"
      crumbs={[{ label: "Vận hành" }, { label: "Duyệt hồ sơ KYC" }]}
    >
      <KycReviewWorkbench />
    </ContractsLayout>
  )
}
