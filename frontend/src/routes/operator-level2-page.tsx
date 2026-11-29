import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { OperatorLevel2Workbench } from "@/features/level2-inspection"

export function OperatorLevel2Page() {
  return (
    <ContractsLayout
      title="Tiếp nhận giám định cấp 2"
      crumbs={[{ label: "Vận hành" }, { label: "Giám định cấp 2" }]}
    >
      <OperatorLevel2Workbench />
    </ContractsLayout>
  )
}
