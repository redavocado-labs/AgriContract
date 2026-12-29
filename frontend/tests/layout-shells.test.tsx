// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it } from "vitest"

import { buildAppNavItems, isConsoleRoute } from "@/routes/layouts/app-nav"
import { AppShell, PublicShell, TwoColumn } from "@/shared/layout"

afterEach(cleanup)

describe("G2 page shells and app navigation", () => {
  it("builds role-scoped navigation items and marks the active route", () => {
    const buyerItems = buildAppNavItems(["BUYER"], "/contracts/123")
    expect(buyerItems.map((i) => i.href)).toEqual([
      "/workspace",
      "/contracts",
      "/workspace/money",
      "/listings",
      "/workspace/messages",
      "/workspace/organization",
      "/workspace/saved",
      "/workspace/rfq",
      "/notifications",
      "/account",
    ])
    expect(buyerItems[1]?.active).toBe(true)

    const operatorItems = buildAppNavItems(["OPERATOR"], "/operations/plot-reviews")
    expect(operatorItems.map((i) => i.href)).toEqual([
      "/operations",
      "/operations/kyc",
      "/operations/organizations",
      "/operations/plot-reviews",
      "/operations/categories",
      "/operations/listings",
      "/operations/milestone-funding",
      "/operations/remedy",
      "/operations/level2",
      "/operations/inspectors",
      "/operations/reputation",
      "/operations/manual-price",
      "/notifications",
      "/account",
    ])
    expect(operatorItems[3]?.active).toBe(true)

    const adminItems = buildAppNavItems(["ADMIN"], "/admin/security")
    expect(adminItems.map((i) => i.href)).toEqual([
      "/admin/audit",
      "/admin/analytics",
      "/admin/level2-organisations",
      "/admin/staff",
      "/admin/security",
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
