// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import {
  FilterPanel,
  ListingCard,
  PriceStrip,
  QuotePanel,
} from "@/features/listings"
import { PlotRow } from "@/features/plots"

afterEach(cleanup)

describe("G3.7 listings and plots domain components", () => {
  it("renders ListingCard with EUDR label, price, and save button", () => {
    const onSave = vi.fn()
    render(
      <MemoryRouter>
        <ListingCard
          id="l-1"
          title="Robusta sàng 18"
          sellerName="HTX Buôn Hồ"
          region="Đắk Lắk"
          quantityAvailableKg={12_000}
          minOrderKg={5_000}
          unitPriceVnd={118_900}
          eudrStatus="PASS"
          reputationScore={92}
          onToggleSave={onSave}
        />
      </MemoryRouter>
    )

    expect(screen.getByText("Đạt sàng lọc rừng")).toBeTruthy()
    expect(screen.getByText("Điểm uy tín 92/100")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem chi tiết Robusta sàng 18" })).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Lưu tin" }))
    expect(onSave).toHaveBeenCalledTimes(1)
  })

  it("renders PriceStrip and FilterPanel with reset action", () => {
    const onChange = vi.fn()
    const onReset = vi.fn()
    render(
      <>
        <PriceStrip
          items={[
            { id: "p1", label: "Robusta Đắk Lắk", priceVnd: 118_900, deltaPercent: 1.5 },
          ]}
        />
        <FilterPanel
          value={{ query: "", provinces: [], eudrOnly: false }}
          provinceOptions={[{ value: "DAK_LAK", label: "Đắk Lắk" }]}
          onChange={onChange}
          onReset={onReset}
        />
      </>
    )

    expect(screen.getByText("Robusta Đắk Lắk")).toBeTruthy()
    expect(screen.getByText("+1,5 %")).toBeTruthy()
    fireEvent.click(screen.getAllByRole("button", { name: "Xoá lọc" })[0]!)
    expect(onReset).toHaveBeenCalledTimes(1)
  })

  it("validates QuotePanel quantity bounds and builds a single-span CTA label", () => {
    const onSubmit = vi.fn()
    const { rerender } = render(
      <QuotePanel
        unitPriceVnd={118_900}
        minOrderKg={5_000}
        availableKg={18_000}
        quantityKg="3000"
        onQuantityChange={() => {}}
        milestoneCount={2}
        onMilestoneCountChange={() => {}}
        onSubmit={onSubmit}
      />
    )

    expect(screen.getAllByText("Ít nhất 5.000 kg").length).toBeGreaterThan(0)
    expect(
      (screen.getByRole("button", { name: /Gửi đề nghị/ }) as HTMLButtonElement).disabled
    ).toBe(true)

    rerender(
      <QuotePanel
        unitPriceVnd={118_900}
        minOrderKg={5_000}
        availableKg={18_000}
        quantityKg="12000"
        onQuantityChange={() => {}}
        milestoneCount={3}
        onMilestoneCountChange={() => {}}
        quote={{
          totalValueVnd: 1_426_800_000,
          depositVnd: 142_680_000,
          lockPerMilestoneVnd: 475_600_000,
        }}
        onSubmit={onSubmit}
      />
    )

    const submitBtn = screen.getByRole("button", {
      name: "Gửi đề nghị · giữ 12.000 kg",
    }) as HTMLButtonElement
    expect(submitBtn.disabled).toBe(false)
    fireEvent.click(submitBtn)
    expect(onSubmit).toHaveBeenCalledTimes(1)
  })

  it("renders PlotRow with exact EUDR badge and link/button semantics", () => {
    const onSelect = vi.fn()
    render(
      <MemoryRouter>
        <PlotRow
          name="Lô Cư M’gar"
          province="Đắk Lắk"
          areaHectares={3.4}
          eudrStatus="VERIFYING"
          onSelect={onSelect}
        />
      </MemoryRouter>
    )

    expect(screen.getByText("Đang xác minh biến động")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Lô Cư M’gar/ }))
    expect(onSelect).toHaveBeenCalledTimes(1)
  })
})
