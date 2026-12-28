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
        subtitle="Đề xuất của bạn chỉ có hiệu lực sau khi trọng tài duyệt."
      />
      <OperatorReputationWorkbench />
    </AppPageShell>
  )
}
