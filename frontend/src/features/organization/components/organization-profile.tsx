import { FactGrid } from "@/shared/ui/fact-grid"
import { ROLE_LABELS, type AppRole } from "@/shared/auth/auth-store"
import { StatusBadge } from "@/shared/ui/status-badge"
import { EmptyState } from "@/shared/ui/empty-state"
import { VerificationBanner } from "./verification-banner"
import type { OrganizationProfile as Profile } from "../api/profile"

const verificationLabels: Record<string, string> = {
  PENDING: "Chờ xác minh",
  VERIFIED: "Đã xác minh",
  REJECTED: "Chưa được chấp thuận",
}

export function OrganizationProfile({ profile }: { profile: Profile }) {
  const unknown = "Chưa có thông tin"
  return (
    <>
      <VerificationBanner status={profile.verificationStatus} />
      <section
        id="organization-profile"
        className="space-y-5 rounded-lg border border-border bg-surface p-5 sm:p-6"
      >
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-h3 font-bold text-text-primary">Thông tin doanh nghiệp</h2>
          <StatusBadge
            variant={
              profile.verificationStatus === "VERIFIED"
                ? "success"
                : profile.verificationStatus === "REJECTED"
                  ? "danger"
                  : "warning"
            }
          >
            {verificationLabels[profile.verificationStatus ?? ""] ||
              "Chưa xác định"}
          </StatusBadge>
        </div>
        <p className="text-meta text-text-secondary">
          Cần sửa thông tin? Liên hệ bộ phận vận hành.
        </p>
        {!profile.organizationName && (
          <EmptyState
            title="Hồ sơ chưa đủ thông tin"
            description="Hệ thống đã có hồ sơ nhưng chưa cung cấp tên tổ chức. Vui lòng liên hệ Bộ phận vận hành; không cần đăng ký lại."
          />
        )}
        <FactGrid
          variant="plain"
          columns={2}
          items={[
            {
              label: "Tên doanh nghiệp",
              value: profile.organizationName || unknown,
              wide: true,
            },
            {
              label: "Vai trò",
              value: ROLE_LABELS[profile.role as AppRole] || unknown,
            },
            { label: "Số điện thoại", value: profile.phone || unknown },
            { label: "Email", value: profile.email || unknown, wide: true },
            { label: "Địa chỉ", value: profile.address || unknown, wide: true },
          ]}
        />
      </section>
    </>
  )
}
