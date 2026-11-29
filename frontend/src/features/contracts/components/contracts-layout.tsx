import { Fragment, type ReactNode } from "react"
import { Link, useLocation } from "react-router-dom"
import { AppSidebar, type SidebarItem } from "@/shared/ui/app-sidebar"
import { TopBar } from "@/shared/ui/top-bar"
import { useAuthStore } from "@/shared/auth/auth-store"
import { AccountMenu, useOrganizationProfile } from "@/features/organization"

export interface Crumb {
  label: string
  to?: string
  mono?: boolean
}

export function ContractsLayout({
  title,
  crumbs = [{ label: "Hợp đồng", to: "/contracts" }],
  aside,
  children,
}: {
  title: ReactNode
  /** In-app breadcrumb (client-side links, no reload). */
  crumbs?: Crumb[]
  /** Right side of the title row, vd a status badge. */
  aside?: ReactNode
  children: ReactNode
}) {
  const profile = useOrganizationProfile()
  const roles = useAuthStore((state) => state.roles)
  const { pathname } = useLocation()
  const party = roles.includes("BUYER") || roles.includes("SELLER")
  const items: SidebarItem[] = [
    ...(party
      ? [
          {
            label: "Hợp đồng của tôi",
            icon: "description",
            href: "/contracts",
            active: pathname.startsWith("/contracts"),
          },
          { label: "Sàn nguồn hàng", icon: "storefront", href: "/listing" },
        ]
      : []),
    ...(roles.includes("SELLER")
      ? [
          {
            label: "Lô đất của tôi",
            icon: "map",
            href: "/seller/plots",
            active: pathname.startsWith("/seller/plots"),
          },
          {
            label: "Đăng bán nguồn hàng",
            icon: "inventory_2",
            href: "/seller/listings",
            active: pathname.startsWith("/seller/listings"),
          },
        ]
      : []),
    ...(roles.includes("ARBITRATOR")
      ? [
          {
            label: "Tranh chấp chờ duyệt",
            icon: "gavel",
            href: "/disputes",
            active:
              pathname === "/disputes" ||
              (pathname.startsWith("/disputes/") &&
                !pathname.startsWith("/disputes/reputation-actions") &&
                !pathname.startsWith("/disputes/force-majeure")),
          },
          {
            label: "Xét bất khả kháng",
            icon: "storm",
            href: "/disputes/force-majeure",
            active: pathname.startsWith("/disputes/force-majeure"),
          },
          {
            label: "Đề xuất gỡ uy tín",
            icon: "verified_user",
            href: "/disputes/reputation-actions",
            active: pathname.startsWith("/disputes/reputation-actions"),
          },
        ]
      : []),
    ...(roles.includes("INSPECTOR")
      ? [
          {
            label: "Nộp biên bản giám định",
            icon: "assignment",
            href: "/inspections",
            active: pathname.startsWith("/inspections"),
          },
        ]
      : []),
    ...(roles.includes("OPERATOR")
      ? [{
          label: "Duyệt hồ sơ KYC",
          icon: "verified_user",
          href: "/operations/kyc",
          active: pathname.startsWith("/operations/kyc"),
        }, {
          label: "Giám định cấp 2",
          icon: "science",
          href: "/operations/level2",
          active: pathname.startsWith("/operations/level2"),
        }, {
          label: "Quản lý uy tín",
          icon: "shield_person",
          href: "/operations/reputation",
          active: pathname.startsWith("/operations/reputation"),
        }, {
          label: "Khoá tiền đợt lỗi",
          icon: "payments",
          href: "/operations/milestone-funding",
          active: pathname.startsWith("/operations/milestone-funding"),
        }, {
          label: "Gửi lại lệnh tiền",
          icon: "restart_alt",
          href: "/operations/remedy",
          active: pathname.startsWith("/operations/remedy"),
        }, {
          label: "Review lô đất",
          icon: "map",
          href: "/operations/plot-reviews",
          active: pathname.startsWith("/operations/plot-reviews"),
        }]
      : []),
    ...(roles.includes("ADMIN")
      ? [{
          label: "Nhật ký bằng chứng",
          icon: "fact_check",
          href: "/admin/audit",
          active: pathname.startsWith("/admin/audit"),
        }, {
          label: "Báo cáo phân tích",
          icon: "monitoring",
          href: "/admin/analytics",
          active: pathname.startsWith("/admin/analytics"),
        }, {
          label: "Tổ chức giám định cấp 2",
          icon: "biotech",
          href: "/admin/level2-organisations",
          active: pathname.startsWith("/admin/level2-organisations"),
        }]
      : []),
    { label: "Hồ sơ doanh nghiệp", icon: "domain", href: "/account" },
  ]
  return (
    <div className="mx-auto flex min-h-screen max-w-[1440px] flex-col gap-4 p-3 md:flex-row md:gap-6 md:p-6">
      <AppSidebar
        className="w-full md:w-60"
        organizationName={profile.data?.organizationName ?? undefined}
        items={items}
      />
      <div className="min-w-0 flex-1 space-y-5">
        <TopBar
          avatar={<AccountMenu />}
          searchPlaceholder={
            profile.data?.organizationName ?? "Hợp đồng của bạn"
          }
          className="h-auto min-h-16 flex-wrap py-3"
        />
        <main className="min-w-0 space-y-5">
          <nav
            aria-label="Breadcrumb"
            className="flex flex-wrap items-center text-sm text-text-secondary"
          >
            {crumbs.map((crumb, index) => (
              <Fragment key={`${crumb.label}-${index}`}>
                {index > 0 && (
                  <span className="mx-1.5 text-border-strong">/</span>
                )}
                {crumb.to ? (
                  <Link
                    to={crumb.to}
                    className={
                      crumb.mono
                        ? "font-mono text-text-primary hover:text-primary"
                        : "text-primary hover:underline"
                    }
                  >
                    {crumb.label}
                  </Link>
                ) : (
                  <span
                    className={
                      crumb.mono
                        ? "font-mono font-medium text-text-primary"
                        : "font-medium text-text-primary"
                    }
                  >
                    {crumb.label}
                  </span>
                )}
              </Fragment>
            ))}
          </nav>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-2xl">{title}</h1>
            {aside}
          </div>
          {children}
        </main>
      </div>
    </div>
  )
}
