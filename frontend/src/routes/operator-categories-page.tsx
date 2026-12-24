import { CategoryReviewPanel } from "@/features/moderation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorCategoriesPage() {
  return (
    <AppPageShell>
      <title>Danh mục sản phẩm — AgriContract</title>
      <PageHeader
        title="Danh mục"
        subtitle="Duyệt đề xuất danh mục mới, gán ngành hàng cà phê và quản lý danh mục đang sử dụng."
      />
      <CategoryReviewPanel />
    </AppPageShell>
  )
}
