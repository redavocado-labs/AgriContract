// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import { AppTopBar, SiteHeader } from "@/shared/layout"

afterEach(cleanup)

describe("G3.6 AppTopBar and SiteHeader", () => {
  it("renders AppTopBar with reputation badge, notification button, and menu toggle", () => {
    const onMenu = vi.fn()
    const onNotify = vi.fn()
    render(
      <MemoryRouter>
        <AppTopBar
          title="Hợp đồng"
          reputationScore={92}
          hasUnreadNotifications
          onMenuClick={onMenu}
          onNotificationClick={onNotify}
        />
      </MemoryRouter>
    )

    expect(screen.getByText("Hợp đồng")).toBeTruthy()
    expect(screen.getByText("Uy tín 92/100")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Mở menu" }))
    expect(onMenu).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole("button", { name: "Thông báo" }))
    expect(onNotify).toHaveBeenCalledTimes(1)
  })

  it("renders SiteHeader with public links and mobile menu toggle", () => {
    render(
      <MemoryRouter initialEntries={["/prices"]}>
        <SiteHeader />
      </MemoryRouter>
    )

    expect(screen.getByRole("link", { name: "Bảng giá tham khảo" }).getAttribute("aria-current")).toBe("page")
    const menuBtn = screen.getByRole("button", { name: "Mở menu" })
    fireEvent.click(menuBtn)
    expect(screen.getByRole("navigation", { name: "Điều hướng di động" })).toBeTruthy()
  })
})
