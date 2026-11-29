import { useParams } from "react-router-dom"
import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { InspectorReportWorkbench } from "@/features/inspections"

/** BF-04 step 15: INSPECTOR upload report file and submit normalized result. */
export function InspectorReportPage() {
  const { contractId = "", milestoneId = "" } = useParams()
  return (
    <ContractsLayout
      title="Nộp biên bản giám định"
      crumbs={[{ label: "Giám định" }, { label: "Nộp biên bản" }]}
    >
      <InspectorReportWorkbench
        initialContractId={contractId}
        initialMilestoneId={milestoneId}
      />
    </ContractsLayout>
  )
}
