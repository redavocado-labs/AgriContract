import { useNavigate, useParams } from "react-router-dom"

import { InspectorReportWorkbench } from "@/features/inspections"
import { InspectorAssignmentList } from "@/features/inspections/components/inspector-assignment-list"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function InspectorReportPage() {
  const { contractId, milestoneId } = useParams()
  const navigate = useNavigate()
  const isDetail = Boolean(contractId && milestoneId)

  return (
    <AppPageShell crumbs={[]}>
      <title>Giám định hiện trường — AgriContract</title>
      <PageHeader
        crumbs={
          isDetail
            ? [
                { label: "Phân công giám định", to: "/inspections" },
                { label: "Nộp biên bản" },
              ]
            : [{ label: "Phân công giám định" }]
        }
        title={isDetail ? "Nộp biên bản giám định" : "Phân công giám định"}
        subtitle="Kiểm định độc lập chất lượng và khối lượng lô hàng, không hiển thị tên bên tranh chấp."
      />
      {isDetail ? (
        <InspectorReportWorkbench
          initialContractId={contractId}
          initialMilestoneId={milestoneId}
        />
      ) : (
        <InspectorAssignmentList
          onSelect={(a) =>
            navigate(
              `/inspections/${encodeURIComponent(a.contractId)}/${encodeURIComponent(a.milestoneId)}`
            )
          }
        />
      )}
    </AppPageShell>
  )
}
