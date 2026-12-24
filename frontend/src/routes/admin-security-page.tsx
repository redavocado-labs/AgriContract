import { SystemLockPanel } from "@/features/security"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function AdminSecurityPage() {
  return (
    <AppPageShell>
      <title>Khoá khẩn cấp — AgriContract</title>
      <PageHeader
        title="Khoá khẩn cấp"
        subtitle="Theo dõi trạng thái và lịch sử khoá khẩn cấp của hệ thống ký quỹ."
      />
      <SystemLockPanel />
    </AppPageShell>
  )
}
