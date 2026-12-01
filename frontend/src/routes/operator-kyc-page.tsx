import { KycReviewWorkbench } from "@/features/kyc"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorKycPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Duyệt KYC doanh nghiệp — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Duyệt KYC" },
        ]}
        title="Duyệt hồ sơ KYC doanh nghiệp"
        subtitle="Xác minh hồ sơ pháp lý và giấy phép kinh doanh trước khi cho phép ký hợp đồng."
      />
      <KycReviewWorkbench />
    </AppPageShell>
  )
}
