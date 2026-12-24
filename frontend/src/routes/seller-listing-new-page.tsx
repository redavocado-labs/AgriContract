import { CreateListingForm } from "@/features/seller-catalog/components/create-listing-form"
import { MyCategoryProposalsCard } from "@/features/seller-catalog/components/my-category-proposals-card"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function SellerListingNewPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Tạo tin bán mới — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Tin bán của tôi", to: "/seller/listings" },
          { label: "Tạo tin bán mới" },
        ]}
        title="Tạo tin bán mới"
        subtitle="Khai báo thông tin sản phẩm, chất lượng cam kết và gắn lô đất nguồn gốc để mở bán trên sàn."
      />
      <CreateListingForm />
      <MyCategoryProposalsCard />
    </AppPageShell>
  )
}
