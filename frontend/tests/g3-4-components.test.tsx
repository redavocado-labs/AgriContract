// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import { afterEach, describe, expect, it } from "vitest"

import { Stepper } from "@/shared/ui/stepper"

afterEach(cleanup)

describe("G3.4 unified Stepper", () => {
  it("renders string steps and object steps with timestamps in vertical and horizontal modes", () => {
    const { container, rerender } = render(
      <Stepper
        steps={[
          { label: "Đã khoá tiền", when: "01/12/2026" },
          { label: "Đang giao", when: "02/12/2026" },
          { label: "Tất toán" },
        ]}
        current={2}
        orientation="vertical"
        currentBadgeLabel="Đang thực hiện"
      />
    )

    expect(screen.getByText("Đã khoá tiền")).toBeTruthy()
    expect(screen.getByText("01/12/2026")).toBeTruthy()
    expect(screen.getByText("Đang thực hiện")).toBeTruthy()
    expect(container.querySelector('[data-orientation="vertical"]')).toBeTruthy()

    rerender(
      <Stepper
        steps={["Bước 1", "Bước 2", "Bước 3"]}
        currentStep={2}
        orientation="horizontal"
      />
    )
    expect(screen.getByText("Bước 2")).toBeTruthy()
    expect(container.querySelector('[data-orientation="horizontal"]')).toBeTruthy()
  })
})
