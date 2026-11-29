import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { ArbitratorReputationWorkbench } from "@/features/reputation"

export function ArbitratorReputationPage() {
  return (
    <ContractsLayout
      title="Duyệt đề xuất quản trị uy tín"
      crumbs={[
        { label: "Tranh chấp", to: "/disputes" },
        { label: "Đề xuất gỡ uy tín" },
      ]}
    >
      <ArbitratorReputationWorkbench />
    </ContractsLayout>
  )
}
