import { OperatorLevel2Workbench } from "@/features/level2-inspection"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorLevel2Page() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Tiếp nhận giám định Level 2 — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Giám định Level 2" },
        ]}
        title="Tiếp nhận giám định Level 2"
        subtitle="Kiểm tra chứng thư giám định từ tổ chức được phép và đối chiếu xác thực thư."
      />
      <OperatorLevel2Workbench />
    </AppPageShell>
  )
}
