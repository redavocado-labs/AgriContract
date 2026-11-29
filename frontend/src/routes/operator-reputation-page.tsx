import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { OperatorReputationWorkbench } from "@/features/reputation"

export function OperatorReputationPage() {
  return (
    <ContractsLayout
      title="Quản lý uy tín & rủi ro AML"
      crumbs={[{ label: "Vận hành" }, { label: "Quản lý uy tín" }]}
    >
      <OperatorReputationWorkbench />
    </ContractsLayout>
  )
}
