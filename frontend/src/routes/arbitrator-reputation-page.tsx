import { ArbitratorReputationWorkbench } from "@/features/reputation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function ArbitratorReputationPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Duyệt đề xuất uy tín — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Tranh chấp", to: "/disputes" },
          { label: "Duyệt khoá uy tín" },
        ]}
        title="Duyệt đề xuất khoá / mở khoá uy tín"
        subtitle="Kiểm tra căn cứ và phê duyệt hoặc từ chối đề xuất từ bộ phận vận hành."
      />
      <ArbitratorReputationWorkbench />
    </AppPageShell>
  )
}
