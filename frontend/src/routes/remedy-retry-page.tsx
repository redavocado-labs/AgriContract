import { useSearchParams } from "react-router-dom"

import { RetryRemedyForm } from "@/features/escrow/components/retry-remedy-form"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function RemedyRetryPage() {
  const [params] = useSearchParams()
  const initialId = params.get("contractId") ?? ""

  return (
    <AppPageShell crumbs={[]}>
      <title>Gửi lại lệnh tiền — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Gửi lại lệnh tiền" },
        ]}
        title="Gửi lại lệnh tiền"
        subtitle="Kích hoạt lại các lệnh chi trả hoặc hoàn tiền bị lỗi từ ngân hàng."
      />
      <RetryRemedyForm key={initialId} initialId={initialId} />
    </AppPageShell>
  )
}
