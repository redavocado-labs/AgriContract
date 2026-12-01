import { AssignUserRoleForm } from "@/features/kyc/components/assign-user-role-form"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { PageHeader } from "@/shared/ui/page-header"

export function AdminRolesPage() {
  return (
    <AppPageShell crumbs={[]}>
      <title>Phân quyền tài khoản — AgriContract</title>
      <PageHeader
        title="Phân quyền tài khoản"
        subtitle="Gán vai trò hệ thống cho tài khoản doanh nghiệp hoặc nhân sự nội bộ."
      />
      <TwoColumn
        aside={
          <aside className="space-y-3 rounded-lg border border-border bg-surface p-5">
            <h2 className="text-h3 font-semibold text-text-primary">
              Nguyên tắc phân tách vai trò
            </h2>
            <ul className="list-disc space-y-2 pl-4 text-meta text-text-secondary">
              <li>
                Mỗi tài khoản đảm nhiệm đúng một vai trò nghiệp vụ, không kiêm
                nhiệm.
              </li>
              <li>
                Quản trị viên chỉ phân quyền, xem nhật ký bằng chứng và báo cáo;
                không trực tiếp duyệt KYC hay phán xử tranh chấp.
              </li>
              <li>
                Thay đổi vai trò được ghi nhận vào nhật ký kiểm toán hệ thống.
              </li>
            </ul>
          </aside>
        }
      >
        <AssignUserRoleForm />
      </TwoColumn>
    </AppPageShell>
  )
}
