// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it } from "vitest"

import { buildAppNavItems, isConsoleRoute } from "@/routes/layouts/app-nav"
import { AppShell, PublicShell, TwoColumn } from "@/shared/layout"

beforeEach(() => localStorage.clear())
afterEach(cleanup)

/** Consecutive items under the same heading, in menu order. */
function menuBySection(items: ReturnType<typeof buildAppNavItems>) {
  const groups: [string | undefined, (string | undefined)[]][] = []
  for (const item of items) {
    const last = groups.at(-1)
    if (last && last[0] === item.section) last[1].push(item.href)
    else groups.push([item.section, [item.href]])
  }
  return groups
}

describe("G2 page shells and app navigation", () => {
  it("builds role-scoped navigation items and marks the active route", () => {
    const buyerItems = buildAppNavItems(["BUYER"], "/contracts/123")
    expect(menuBySection(buyerItems)).toEqual([
      [undefined, ["/workspace", "/notifications", "/workspace/messages"]],
      ["Giao dịch", ["/contracts", "/workspace/money"]],
      ["Mua hàng", ["/listings", "/workspace/saved", "/workspace/rfq"]],
      ["Doanh nghiệp", ["/account", "/workspace/organization"]],
    ])
    expect(buyerItems.filter((i) => i.active).map((i) => i.href)).toEqual(["/contracts"])

    const sellerItems = buildAppNavItems(["SELLER"], "/seller/plots")
    expect(menuBySection(sellerItems)[2]).toEqual([
      "Bán hàng",
      ["/seller/listings", "/seller/plots", "/listings"],
    ])

    const operatorItems = buildAppNavItems(["OPERATOR"], "/operations/plot-reviews")
    expect(menuBySection(operatorItems)).toEqual([
      [undefined, ["/operations", "/notifications", "/account"]],
      [
        "Duyệt hồ sơ",
        ["/operations/kyc", "/operations/organizations", "/operations/plot-reviews", "/operations/listings"],
      ],
      ["Tiền", ["/operations/milestone-funding", "/operations/remedy"]],
      [
        "Giám định & uy tín",
        ["/operations/level2", "/operations/inspectors", "/operations/reputation"],
      ],
      [
        "Dữ liệu sàn",
        [
          "/operations/categories",
          "/operations/manual-price",
          "/operations/dead-letters",
        ],
      ],
    ])
    expect(operatorItems.filter((i) => i.active).map((i) => i.href)).toEqual([
      "/operations/plot-reviews",
    ])

    const adminItems = buildAppNavItems(["ADMIN"], "/admin/security")
    expect(adminItems.map((i) => i.href)).toEqual([
      "/admin/audit",
      "/admin/analytics",
      "/admin/level2-organisations",
      "/admin/staff",
      "/admin/security",
      "/admin/dead-letters",
      "/notifications",
      "/account",
    ])
    expect(adminItems[4]?.active).toBe(true)

    expect(isConsoleRoute("/operations/remedy")).toBe(true)
    expect(isConsoleRoute("/disputes")).toBe(true)
    expect(isConsoleRoute("/admin/audit")).toBe(true)
    expect(isConsoleRoute("/contracts")).toBe(false)
  })

  it("renders AppShell with breadcrumbs, title, and collapsible mobile menu toggle", () => {
    render(
      <MemoryRouter>
        <AppShell
          items={[
            { label: "Hợp đồng của tôi", icon: "description", href: "/contracts", active: true },
          ]}
          organizationName="HTX Cà phê Buôn Hồ"
          title="Chi tiết hợp đồng"
          accountSlot={<button type="button">Đăng xuất</button>}
          crumbs={[
            { label: "Hợp đồng", to: "/contracts" },
            { label: "HĐ-0142", mono: true },
          ]}
        >
          <p>Nội dung chính</p>
        </AppShell>
      </MemoryRouter>
    )

    expect(screen.getByRole("heading", { name: "Chi tiết hợp đồng" })).toBeTruthy()
    expect(screen.getByText("HĐ-0142")).toBeTruthy()
    expect(screen.getByText("Nội dung chính")).toBeTruthy()

    const menuButton = screen.getByRole("button", { name: "Mở menu" })
    expect(menuButton.getAttribute("aria-expanded")).toBe("false")
    // Closed: only the desktop side menu has it; phones get it inside the menu.
    expect(screen.getAllByRole("button", { name: "Đăng xuất" })).toHaveLength(1)
    fireEvent.click(menuButton)
    expect(menuButton.getAttribute("aria-expanded")).toBe("true")
    expect(screen.getAllByRole("button", { name: "Đăng xuất" })).toHaveLength(2)
  })

  it("starts a long menu with only the current group open and remembers toggles", () => {
    const renderAt = (pathname: string) =>
      render(
        <MemoryRouter>
          <AppShell items={buildAppNavItems(["OPERATOR"], pathname)}>
            <p>Nội dung</p>
          </AppShell>
        </MemoryRouter>
      )
    const expanded = (name: string) =>
      screen.getByRole("button", { name }).getAttribute("aria-expanded")

    renderAt("/operations/kyc")
    expect(expanded("Duyệt hồ sơ")).toBe("true")
    expect(screen.getByRole("link", { name: "Duyệt KYC" })).toBeTruthy()
    expect(screen.queryByRole("link", { name: "Danh mục" })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Tiền" }))
    fireEvent.click(screen.getByRole("button", { name: "Duyệt hồ sơ" }))
    expect(screen.getByRole("link", { name: "Gửi lại lệnh tiền" })).toBeTruthy()
    expect(screen.queryByRole("link", { name: "Duyệt KYC" })).toBeNull()

    cleanup()
    renderAt("/operations")
    expect(expanded("Tiền")).toBe("true")
    expect(expanded("Duyệt hồ sơ")).toBe("false")

    cleanup()
    renderAt("/operations/kyc")
    expect(expanded("Duyệt hồ sơ")).toBe("true")
  })

  it("keeps every group open in a short menu", () => {
    render(
      <MemoryRouter>
        <AppShell items={buildAppNavItems(["BUYER"], "/workspace")}>
          <p>Nội dung</p>
        </AppShell>
      </MemoryRouter>
    )
    expect(screen.getByRole("link", { name: "Yêu cầu báo giá" })).toBeTruthy()
  })

  it("renders PublicShell and TwoColumn with fixed side column widths", () => {
    const { container } = render(
      <MemoryRouter>
        <PublicShell header={<header>Header công khai</header>}>
          <TwoColumn aside={<div>Cột phụ</div>} asideWidth={384} asideFirstOnMobile>
            <div>Cột chính</div>
          </TwoColumn>
        </PublicShell>
      </MemoryRouter>
    )

    expect(screen.getByText("Header công khai")).toBeTruthy()
    expect(screen.getByText("Cột chính")).toBeTruthy()
    expect(screen.getByText("Cột phụ")).toBeTruthy()
    const twoCol = container.querySelector('[data-slot="two-column"]')
    expect(twoCol?.className).toContain("lg:grid-cols-[minmax(0,1fr)_384px]")
  })
})
