import { OperatorReputationWorkbench } from "@/features/reputation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorReputationPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Quản trị uy tín (Vận hành) — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Quản trị uy tín" },
        ]}
        title="Quản trị khoá uy tín & cảnh báo rủi ro"
        subtitle="Theo dõi cụm rủi ro và tạo đề xuất khoá/mở khoá uy tín theo quy trình maker-checker."
      />
      <OperatorReputationWorkbench />
    </AppPageShell>
  )
}
