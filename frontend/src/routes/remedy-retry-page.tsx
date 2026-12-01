import { Link, useSearchParams } from "react-router-dom"

import { RetryRemedyForm } from "@/features/escrow/components/retry-remedy-form"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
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
      <TwoColumn
        aside={
          <aside className="space-y-4 rounded-lg border border-border bg-surface p-5">
            <div className="space-y-1">
              <h2 className="text-h3 font-semibold text-text-primary">
                Lấy mã hợp đồng ở đâu?
              </h2>
              <p className="text-caption text-text-secondary">
                Hệ thống gửi cảnh báo tự động khi một lệnh chi trả hoặc hoàn tiền
                thất bại sau hết số lần thử lại.
              </p>
            </div>
            <ol className="list-decimal space-y-2 pl-4 text-meta text-text-secondary">
              <li>
                Mở email cảnh báo lỗi lệnh tiền gửi về hộp thư vận hành để lấy{" "}
                <span className="font-medium text-text-primary">mã hợp đồng</span>{" "}
                (UUID).
              </li>
              <li>
                Xác nhận nguyên nhân phía ngân hàng (tài khoản, kết nối, hạn mức)
                đã được khắc phục.
              </li>
              <li>
                Dán mã hợp đồng vào biểu mẫu bên cạnh. Hệ thống chỉ gửi lại các
                lệnh đang ở trạng thái lỗi; hợp đồng không có lệnh lỗi sẽ được bỏ
                qua an toàn.
              </li>
            </ol>
            <div className="border-t border-border-soft pt-3 text-caption text-text-secondary">
              Cần xử lý đợt giao khoá tiền bị lỗi?{" "}
              <Link
                to="/operations/funding-failures"
                className="font-medium text-primary hover:underline"
              >
                Xem đợt khoá tiền lỗi
              </Link>
            </div>
          </aside>
        }
      >
        <RetryRemedyForm key={initialId} initialId={initialId} />
      </TwoColumn>
    </AppPageShell>
  )
}
