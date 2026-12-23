import { InspectorLicencesWorkbench } from "@/features/staff"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorInspectorsPage() {
  return (
    <AppPageShell>
      <title>Giấy phép giám định viên — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Giấy phép giám định viên" },
        ]}
        title="Giấy phép giám định viên"
        subtitle="Nhập hạn giấy phép sau khi đối chiếu chứng chỉ để giám định viên đủ điều kiện nhận phân công."
      />
      <InspectorLicencesWorkbench />
    </AppPageShell>
  )
}
