import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import { AdminAllowlistWorkbench } from "@/features/level2-inspection"

export function AdminLevel2OrganisationsPage() {
  return (
    <ContractsLayout
      title="Danh sách tổ chức giám định cấp 2"
      crumbs={[{ label: "Quản trị" }, { label: "Tổ chức giám định cấp 2" }]}
    >
      <AdminAllowlistWorkbench />
    </ContractsLayout>
  )
}
