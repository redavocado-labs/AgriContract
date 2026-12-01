import type { SidebarItem } from "@/shared/ui/app-sidebar"

/**
 * Builds the left-hand navigation menu for authenticated app pages based on
 * the current user's roles and pathname (moved out of ContractsLayout in G2).
 */
export function buildAppNavItems(
  roles: readonly string[],
  pathname: string
): SidebarItem[] {
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")

  return [
    ...(isParty
      ? [
          {
            label: "Việc cần làm",
            icon: "dashboard",
            href: "/workspace",
            active: pathname === "/workspace",
          },
          {
            label: "Hợp đồng của tôi",
            icon: "description",
            href: "/contracts",
            active: pathname.startsWith("/contracts"),
          },
          {
            label: "Sàn nguồn hàng",
            icon: "storefront",
            href: "/listings",
            active:
              pathname.startsWith("/listing") ||
              pathname.startsWith("/listings"),
          },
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
            label: "Tin bán của tôi",
            icon: "inventory_2",
            href: "/seller/listings",
            active: pathname.startsWith("/seller/listings"),
          },
        ]
      : []),
    ...(roles.includes("INSPECTOR")
      ? [
          {
            label: "Phân công giám định",
            icon: "fact_check",
            href: "/inspections",
            active: pathname.startsWith("/inspections"),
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
                !pathname.startsWith("/disputes/force-majeure") &&
                !pathname.startsWith("/disputes/reputation-actions")),
          },
          {
            label: "Bất khả kháng chờ xét",
            icon: "thunderstorm",
            href: "/disputes/force-majeure",
            active: pathname.startsWith("/disputes/force-majeure"),
          },
          {
            label: "Duyệt khoá uy tín",
            icon: "shield_person",
            href: "/disputes/reputation-actions",
            active: pathname.startsWith("/disputes/reputation-actions"),
          },
        ]
      : []),
    ...(roles.includes("OPERATOR")
      ? [
          {
            label: "Tổng quan vận hành",
            icon: "dashboard",
            href: "/operations",
            active: pathname === "/operations",
          },
          {
            label: "Duyệt KYC",
            icon: "badge",
            href: "/operations/kyc",
            active: pathname.startsWith("/operations/kyc"),
          },
          {
            label: "Review lô đất",
            icon: "map",
            href: "/operations/plot-reviews",
            active: pathname.startsWith("/operations/plot-reviews"),
          },
          {
            label: "Đợt khoá tiền lỗi",
            icon: "account_balance_wallet",
            href: "/operations/milestone-funding",
            active: pathname.startsWith("/operations/milestone-funding"),
          },
          {
            label: "Gửi lại lệnh tiền",
            icon: "restart_alt",
            href: "/operations/remedy",
            active: pathname.startsWith("/operations/remedy"),
          },
          {
            label: "Giám định Level 2",
            icon: "verified",
            href: "/operations/level2",
            active: pathname.startsWith("/operations/level2"),
          },
          {
            label: "Quản trị uy tín",
            icon: "policy",
            href: "/operations/reputation",
            active: pathname.startsWith("/operations/reputation"),
          },
          {
            label: "Nhập giá tham khảo",
            icon: "price_change",
            href: "/operations/manual-price",
            active: pathname.startsWith("/operations/manual-price"),
          },
        ]
      : []),
    ...(roles.includes("ADMIN")
      ? [
          {
            label: "Nhật ký bằng chứng",
            icon: "fact_check",
            href: "/admin/audit",
            active: pathname.startsWith("/admin/audit"),
          },
          {
            label: "Báo cáo phân tích",
            icon: "monitoring",
            href: "/admin/analytics",
            active: pathname.startsWith("/admin/analytics"),
          },
          {
            label: "Tổ chức Level 2",
            icon: "verified_user",
            href: "/admin/level2-organisations",
            active: pathname.startsWith("/admin/level2-organisations"),
          },
          {
            label: "Phân quyền tài khoản",
            icon: "admin_panel_settings",
            href: "/admin/roles",
            active: pathname.startsWith("/admin/roles"),
          },
        ]
      : []),
    {
      label: "Hồ sơ doanh nghiệp",
      icon: "domain",
      href: "/account",
      active: pathname.startsWith("/account"),
    },
  ]
}

export function isConsoleRoute(pathname: string): boolean {
  return (
    pathname.startsWith("/operations") ||
    pathname.startsWith("/disputes") ||
    pathname.startsWith("/admin")
  )
}
