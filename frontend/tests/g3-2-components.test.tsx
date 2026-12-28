// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import { ActionRow } from "@/shared/ui/action-row"
import { KeyValueList } from "@/shared/ui/key-value-list"

afterEach(cleanup)

describe("G3.2 ActionRow and KeyValueList", () => {
  it("renders ActionRow as a link or button with highlight border", () => {
    const onAction = vi.fn()
    const { container, rerender } = render(
      <MemoryRouter>
        <ActionRow
          lead={<span className="ms">scale</span>}
          title="Đợt 2 · HĐ-2026-0142"
          badge="Đến lượt bạn cân hàng"
          tone="info"
          meta="12.000 kg · Robusta Buôn Hồ"
          due="Hạn: 17:00 thứ Tư 02/12 (giờ VN)"
          dueTone="warn"
          cta="Ghi nhận cân"
          ctaVariant="default"
          to="/contracts/c1/milestones/m2"
          highlight
        />
      </MemoryRouter>
    )

    expect(screen.getByText("Đợt 2 · HĐ-2026-0142")).toBeTruthy()
    expect(screen.getByText("Đến lượt bạn cân hàng")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Ghi nhận cân" })).toBeTruthy()
    expect(container.querySelector('[data-slot="action-row"]')?.className).toContain(
      "border-l-info"
    )

    rerender(
      <MemoryRouter>
        <ActionRow
          lead={<span>#2</span>}
          title="Duyệt hồ sơ"
          cta="Mở hồ sơ"
          onAction={onAction}
        />
      </MemoryRouter>
    )
    fireEvent.click(screen.getByRole("button", { name: "Mở hồ sơ" }))
    expect(onAction).toHaveBeenCalledTimes(1)
  })

  it("renders KeyValueList with stackOnNarrow default true and nowrap values", () => {
    const { container } = render(
      <KeyValueList
        items={[
          { label: "Tổng tiền đợt", value: "1.426.800.000 ₫", tone: "locked" },
          { label: "Đơn giá", value: "118.900 ₫/kg" },
        ]}
      />
    )

    expect(screen.getByText("1.426.800.000 ₫")).toBeTruthy()
    const valueEl = screen.getByText("1.426.800.000 ₫")
    expect(valueEl.className).toContain("whitespace-nowrap")
    expect(valueEl.className).toContain("text-locked")
    expect(container.querySelector(".grid-cols-1")).toBeTruthy()
  })
})
