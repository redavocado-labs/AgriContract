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
    ...(roles.includes("ARBITRATOR")
      ? [
          {
            label: "Tranh chấp chờ duyệt",
            icon: "gavel",
            href: "/disputes",
            active: pathname.startsWith("/disputes"),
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
            label: "Gửi lại lệnh tiền",
            icon: "restart_alt",
            href: "/operations/remedy",
            active: pathname.startsWith("/operations/remedy"),
          },
          {
            label: "Review lô đất",
            icon: "map",
            href: "/operations/plot-reviews",
            active: pathname.startsWith("/operations/plot-reviews"),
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
