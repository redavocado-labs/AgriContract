// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import { NextStep } from "@/shared/ui/next-step"

afterEach(cleanup)

describe("G3.3 NextStep", () => {
  it("renders action tone with link CTA and warn tone with button CTA", () => {
    const onAction = vi.fn()
    const { container, rerender } = render(
      <MemoryRouter>
        <NextStep
          tone="action"
          heading="Đến lượt bạn cân hàng đợt 2"
          detail="Hạn giao: 17:00 thứ Tư 02/12 (giờ VN)"
          cta="Ghi nhận cân"
          to="/contracts/c1/milestones/m2"
        />
      </MemoryRouter>
    )

    expect(screen.getByText("Đến lượt bạn cân hàng đợt 2")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Ghi nhận cân" })).toBeTruthy()
    expect(container.querySelector('[data-slot="next-step"]')?.className).toContain(
      "bg-info-tint"
    )

    rerender(
      <MemoryRouter>
        <NextStep
          tone="warn"
          heading="Đang chờ xác minh biến động"
          cta="Xem chi tiết"
          onAction={onAction}
        />
      </MemoryRouter>
    )
    expect(container.querySelector('[data-slot="next-step"]')?.className).toContain(
      "bg-warning-tint"
    )
    fireEvent.click(screen.getByRole("button", { name: "Xem chi tiết" }))
    expect(onAction).toHaveBeenCalledTimes(1)
  })
})
