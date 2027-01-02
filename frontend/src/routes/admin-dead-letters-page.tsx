import { DeadLetterQueueView } from "@/features/dead-letters"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function AdminDeadLettersPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Thông điệp lỗi chờ duyệt — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Quản trị", to: "/admin/audit" },
          { label: "Thông điệp lỗi chờ duyệt" },
        ]}
        title="Thông điệp lỗi chờ duyệt"
        subtitle="Xem xét và duyệt hoặc từ chối đề xuất gửi lại thông điệp thuộc các hàng đợi cần kiểm soát hai người."
      />
      <DeadLetterQueueView roleMode="ADMIN" />
    </AppPageShell>
  )
}
