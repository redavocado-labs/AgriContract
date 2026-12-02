import {
  NotificationListPanel,
  NotificationPreferencesCard,
} from "@/features/notifications"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { PageHeader } from "@/shared/ui/page-header"

export function NotificationsPage() {
  return (
    <AppPageShell>
      <title>Thông báo — AgriContract</title>
      <PageHeader
        title="Thông báo"
        subtitle="Theo dõi cập nhật hợp đồng, đợt giao hàng, ký quỹ và tuỳ chỉnh email thông báo."
      />
      <TwoColumn aside={<NotificationPreferencesCard />}>
        <NotificationListPanel />
      </TwoColumn>
    </AppPageShell>
  )
}
