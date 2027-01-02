import { DeadLetterQueueView } from "@/features/dead-letters"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorDeadLettersPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Thông điệp lỗi — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Thông điệp lỗi" },
        ]}
        title="Thông điệp lỗi"
        subtitle="Xem các thông điệp xử lý lỗi theo từng dịch vụ để gửi lại, đề xuất Quản trị viên duyệt hoặc cất đi."
      />
      <DeadLetterQueueView roleMode="OPERATOR" />
    </AppPageShell>
  )
}
