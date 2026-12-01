import { Link } from "react-router-dom"

import { ManualPriceForm } from "@/features/listings/components/manual-price-form"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { PageHeader } from "@/shared/ui/page-header"

export function OperatorManualPricePage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Nhập giá tham khảo — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Nhập giá tham khảo" },
        ]}
        title="Nhập giá tham khảo thủ công"
        subtitle="Bổ sung giá cà phê tham khảo khi nguồn đồng bộ tự động tạm gián đoạn."
      />
      <TwoColumn
        aside={
          <aside className="space-y-3 rounded-lg border border-border bg-surface p-5">
            <h2 className="text-h3 font-semibold text-text-primary">
              Lưu ý ghi nhận
            </h2>
            <ul className="list-disc space-y-2 pl-4 text-meta text-text-secondary">
              <li>Áp dụng cho nhóm hàng Cà phê, ngày không vượt quá hôm nay.</li>
              <li>Cần ghi rõ nguồn tham chiếu và lý do nhập thủ công để đối chiếu.</li>
              <li>Giá mới sẽ hiển thị ngay trên bảng giá tham khảo công khai.</li>
            </ul>
            <div className="border-t border-border-soft pt-3 text-caption">
              <Link to="/prices" className="font-medium text-primary hover:underline">
                Xem bảng giá tham khảo
              </Link>
            </div>
          </aside>
        }
      >
        <ManualPriceForm />
      </TwoColumn>
    </AppPageShell>
  )
}
