// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"

import { PublicHeader } from "@/routes/layouts/public-header"

const state = vi.hoisted(() => ({
  auth: { authenticated: true, email: "a@example.com", roles: ["BUYER"] as string[] },
  unread: 2,
  logout: vi.fn(),
}))

vi.mock("@/shared/auth/auth-store", () => ({ useAuthStore: () => state.auth }))
vi.mock("@/shared/auth/keycloak", () => ({ logout: state.logout }))
vi.mock("@/features/notifications", () => ({
  useUnreadNotificationCount: () => ({ data: state.unread }),
}))
vi.mock("@/features/organization", async () => ({
  ...(await import("@/features/organization/components/account-menu")),
  ...(await import("@/features/organization/hooks/use-account-menu")),
}))
vi.mock("@/features/organization/hooks/use-organization-profile", () => ({
  useOrganizationProfile: () => ({ data: { organizationName: "Công ty Nam Sơn" } }),
}))

function openMenu(name: string) {
  render(
    <MemoryRouter>
      <PublicHeader />
    </MemoryRouter>
  )
  fireEvent.click(screen.getByRole("button", { name }))
  return within(screen.getByRole("navigation", { name: "Điều hướng di động" }))
}

beforeEach(() => {
  state.auth = { authenticated: true, email: "a@example.com", roles: ["BUYER"] }
  state.logout.mockReset()
})
afterEach(cleanup)

describe("PublicHeader narrow menu", () => {
  it("lists public links and account items in one menu, then closes on navigation", () => {
    const menu = openMenu("Mở menu (2 thông báo chưa đọc)")

    expect(menu.getByRole("link", { name: "Sàn nguồn hàng" })).toBeTruthy()
    expect(menu.getByText("Công ty Nam Sơn")).toBeTruthy()
    expect(menu.getByRole("link", { name: /Thông báo/ }).textContent).toContain("2")
    fireEvent.click(menu.getByRole("link", { name: /Hợp đồng của tôi/ }))
    expect(screen.queryByRole("navigation", { name: "Điều hướng di động" })).toBeNull()
  })

  it("keeps the menu open and reports a failed logout", async () => {
    state.logout.mockRejectedValue(new Error("offline"))
    const menu = openMenu("Mở menu (2 thông báo chưa đọc)")

    fireEvent.click(menu.getByRole("button", { name: /Đăng xuất/ }))
    await waitFor(() => expect(menu.getByRole("alert").textContent).toBe("Chưa đăng xuất được."))
  })

  it("offers login and registration in the menu when signed out", () => {
    state.auth = { authenticated: false, email: "", roles: [] }
    const menu = openMenu("Mở menu")

    expect(menu.getByRole("link", { name: "Đăng ký" })).toBeTruthy()
    expect(menu.queryByText("Đăng xuất")).toBeNull()
    expect(menu.getByRole("link", { name: "Đăng nhập" })).toBeTruthy()
  })
})
