import { useState } from "react"
import {
  StaffAccountsWorkbench,
  canCreateStaffAccount,
} from "@/features/staff"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Button } from "@/shared/ui/button"
import { PageHeader } from "@/shared/ui/page-header"

export function AdminStaffPage() {
  const roles = useAuthStore((state) => state.roles)
  const [createOpen, setCreateOpen] = useState(false)
  const canCreate = canCreateStaffAccount(roles)

  return (
    <AppPageShell>
      <title>Tài khoản nhân viên — AgriContract</title>
      <PageHeader
        crumbs={[
          { label: "Quản trị" },
          { label: "Tài khoản nhân viên" },
        ]}
        title="Tài khoản nhân viên"
        subtitle="Tạo tài khoản nhân sự vận hành, trọng tài, giám định và quản lý khoá hoặc mở khoá truy cập."
        action={
          canCreate ? (
            <Button type="button" onClick={() => setCreateOpen(true)}>
              <span>Tạo tài khoản</span>
            </Button>
          ) : undefined
        }
      />
      <StaffAccountsWorkbench
        createOpen={createOpen}
        onCreateOpenChange={setCreateOpen}
      />
    </AppPageShell>
  )
}
