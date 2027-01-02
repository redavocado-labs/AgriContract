import type { SidebarItem } from "@/shared/ui/app-sidebar"

/**
 * Builds the app menu (desktop side menu and phone "Menu") for the user's roles.
 * Daily items come first without a heading; the rest is grouped by `section`.
 * Roles with few items (inspector, arbitrator, admin) stay flat.
 */
export function buildAppNavItems(
  roles: readonly string[],
  pathname: string,
  unreadNotifications = 0
): SidebarItem[] {
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const isOperator = roles.includes("OPERATOR")
  const notifications: SidebarItem = {
    label: "Thông báo",
    icon: "notifications",
    href: "/notifications",
    active: pathname.startsWith("/notifications"),
    badge: unreadNotifications > 0 ? unreadNotifications : undefined,
  }
  const marketplace: SidebarItem = {
    label: "Sàn nguồn hàng",
    icon: "storefront",
    href: "/listings",
    active: pathname.startsWith("/listing"),
    section: roles.includes("BUYER") ? "Mua hàng" : "Bán hàng",
  }
  const account: SidebarItem = {
    label: isParty ? "Hồ sơ doanh nghiệp" : "Tài khoản & bảo mật",
    icon: isParty ? "domain" : "person",
    href: "/account",
    active: pathname.startsWith("/account"),
    section: isParty ? "Doanh nghiệp" : undefined,
  }

  return [
    ...(isParty
      ? [
          {
            label: "Việc cần làm",
            icon: "dashboard",
            href: "/workspace",
            active: pathname === "/workspace",
          },
        ]
      : []),
    ...(isOperator
      ? [
          {
            label: "Tổng quan vận hành",
            icon: "dashboard",
            href: "/operations",
            active: pathname === "/operations",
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
            label: "Tổ chức cấp 2",
            icon: "verified_user",
            href: "/admin/level2-organisations",
            active: pathname.startsWith("/admin/level2-organisations"),
          },
          {
            label: "Tài khoản nhân viên",
            icon: "admin_panel_settings",
            href: "/admin/staff",
            active: pathname.startsWith("/admin/staff"),
          },
          {
            label: "Khoá khẩn cấp",
            icon: "lock",
            href: "/admin/security",
            active: pathname.startsWith("/admin/security"),
          },
          {
            label: "Thông điệp lỗi chờ duyệt",
            icon: "pending_actions",
            href: "/admin/dead-letters",
            active: pathname.startsWith("/admin/dead-letters"),
          },
        ]
      : []),
    notifications,
    ...(isParty ? [] : [account]),
    ...(isParty
      ? [
          {
            label: "Tin nhắn",
            icon: "chat",
            href: "/workspace/messages",
            active: pathname.startsWith("/workspace/messages"),
          },
          {
            label: "Hợp đồng của tôi",
            section: "Giao dịch",
            icon: "description",
            href: "/contracts",
            active: pathname.startsWith("/contracts"),
          },
          {
            label: "Tiền & ký quỹ",
            section: "Giao dịch",
            icon: "account_balance_wallet",
            href: "/workspace/money",
            active: pathname.startsWith("/workspace/money"),
          },
        ]
      : []),
    ...(roles.includes("BUYER")
      ? [
          marketplace,
          {
            label: "Tin đã lưu",
            section: "Mua hàng",
            icon: "bookmark",
            href: "/workspace/saved",
            active: pathname.startsWith("/workspace/saved"),
          },
          {
            label: "Yêu cầu báo giá",
            section: "Mua hàng",
            icon: "request_quote",
            href: "/workspace/rfq",
            active: pathname.startsWith("/workspace/rfq"),
          },
        ]
      : []),
    ...(roles.includes("SELLER")
      ? [
          {
            label: "Tin bán của tôi",
            section: "Bán hàng",
            icon: "inventory_2",
            href: "/seller/listings",
            active: pathname.startsWith("/seller/listings"),
          },
          {
            label: "Lô đất của tôi",
            section: "Bán hàng",
            icon: "map",
            href: "/seller/plots",
            active: pathname.startsWith("/seller/plots"),
          },
          // Buyers already have it under "Mua hàng".
          ...(roles.includes("BUYER") ? [] : [marketplace]),
        ]
      : []),
    ...(isOperator
      ? [
          {
            label: "Duyệt KYC",
            section: "Duyệt hồ sơ",
            icon: "badge",
            href: "/operations/kyc",
            active: pathname.startsWith("/operations/kyc"),
          },
          {
            label: "Duyệt tổ chức (2 bước)",
            section: "Duyệt hồ sơ",
            icon: "corporate_fare",
            href: "/operations/organizations",
            active: pathname.startsWith("/operations/organizations"),
          },
          {
            label: "Xem xét lô đất",
            section: "Duyệt hồ sơ",
            icon: "map",
            href: "/operations/plot-reviews",
            active: pathname.startsWith("/operations/plot-reviews"),
          },
          {
            label: "Kiểm duyệt tin bán",
            section: "Duyệt hồ sơ",
            icon: "storefront",
            href: "/operations/listings",
            active: pathname.startsWith("/operations/listings"),
          },
          {
            label: "Đợt khoá tiền lỗi",
            section: "Tiền",
            icon: "account_balance_wallet",
            href: "/operations/milestone-funding",
            active: pathname.startsWith("/operations/milestone-funding"),
          },
          {
            label: "Gửi lại lệnh tiền",
            section: "Tiền",
            icon: "restart_alt",
            href: "/operations/remedy",
            active: pathname.startsWith("/operations/remedy"),
          },
          {
            label: "Giám định cấp 2",
            section: "Giám định & uy tín",
            icon: "verified",
            href: "/operations/level2",
            active: pathname.startsWith("/operations/level2"),
          },
          {
            label: "Giấy phép giám định viên",
            section: "Giám định & uy tín",
            icon: "assignment_turned_in",
            href: "/operations/inspectors",
            active: pathname.startsWith("/operations/inspectors"),
          },
          {
            label: "Quản trị uy tín",
            section: "Giám định & uy tín",
            icon: "policy",
            href: "/operations/reputation",
            active: pathname.startsWith("/operations/reputation"),
          },
          {
            label: "Danh mục",
            section: "Dữ liệu sàn",
            icon: "inventory_2",
            href: "/operations/categories",
            active: pathname.startsWith("/operations/categories"),
          },
          {
            label: "Nhập giá tham khảo",
            section: "Dữ liệu sàn",
            icon: "price_change",
            href: "/operations/manual-price",
            active: pathname.startsWith("/operations/manual-price"),
          },
          {
            label: "Thông điệp lỗi",
            section: "Dữ liệu sàn",
            icon: "running_with_errors",
            href: "/operations/dead-letters",
            active: pathname.startsWith("/operations/dead-letters"),
          },
        ]
      : []),
    ...(isParty
      ? [
          account,
          {
            label: "Tổ chức & thành viên",
            section: "Doanh nghiệp",
            icon: "groups",
            href: "/workspace/organization",
            active: pathname.startsWith("/workspace/organization"),
          },
        ]
      : []),
  ]
}

export function isConsoleRoute(pathname: string): boolean {
  return (
    pathname.startsWith("/operations") ||
    pathname.startsWith("/disputes") ||
    pathname.startsWith("/admin")
  )
}
