import { AdminAllowlistWorkbench } from "@/features/level2-inspection"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function AdminLevel2OrganisationsPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Tổ chức giám định Level 2 — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Quản trị" },
          { label: "Tổ chức giám định Level 2" },
        ]}
        title="Danh sách tổ chức giám định Level 2"
        subtitle="Quản lý danh sách tổ chức giám định độc lập được phép nộp chứng thư Level 2."
      />
      <AdminAllowlistWorkbench />
    </AppPageShell>
  )
}
