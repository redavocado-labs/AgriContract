import { ListingModerationPanel } from "@/features/moderation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorListingsPage() {
  return (
    <AppPageShell>
      <title>Kiểm duyệt tin bán — AgriContract</title>
      <PageHeader
        title="Kiểm duyệt tin bán"
        subtitle="Tạm ẩn hoặc hiển thị lại tin bán vi phạm mà không ảnh hưởng các hợp đồng đã giữ chỗ."
      />
      <ListingModerationPanel />
    </AppPageShell>
  )
}
