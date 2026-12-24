import { useSearchParams } from "react-router-dom"

import { FailedMoneyLegsQueue } from "@/features/escrow"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function RemedyRetryPage() {
  const [params] = useSearchParams()
  const highlightContractId = params.get("contractId")

  return (
    <AppPageShell crumbs={[]}>
      <title>Lệnh tiền lỗi — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Gửi lại lệnh tiền" },
        ]}
        title="Gửi lại lệnh tiền"
        subtitle="Theo dõi các lệnh khoá cọc, chế tài và thanh toán bị lỗi từ ngân hàng và gửi lại sau khi đã khắc phục nguyên nhân."
      />
      <FailedMoneyLegsQueue highlightContractId={highlightContractId} />
    </AppPageShell>
  )
}
