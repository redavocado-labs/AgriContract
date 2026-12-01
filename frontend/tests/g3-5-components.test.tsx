// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import { afterEach, describe, expect, it, vi } from "vitest"

import { Deadline } from "@/shared/ui/deadline"

afterEach(cleanup)

describe("G3.5 unified Deadline", () => {
  it("renders relative pill and inline formats from dueAt", () => {
    const futureTwoDays = new Date(Date.now() + 2 * 86_400_000 + 60_000)
    const pastTwoDays = new Date(Date.now() - 2 * 86_400_000 - 60_000)

    const { rerender } = render(<Deadline dueAt={futureTwoDays} label="Hạn giao" />)
    expect(screen.getByText(/Hạn giao · còn \d+ ngày/)).toBeTruthy()

    rerender(<Deadline dueAt={pastTwoDays} format="inline" />)
    expect(screen.getByText(/quá hạn 2 ngày/)).toBeTruthy()
  })

  it("renders OTP clock countdown and triggers onExpire when at zero", () => {
    const onExpire = vi.fn()
    const { rerender } = render(<Deadline seconds={292} format="inline" />)
    expect(screen.getByText("04:52")).toBeTruthy()

    rerender(<Deadline seconds={0} format="inline" onExpire={onExpire} />)
    expect(screen.getByText("00:00")).toBeTruthy()
    expect(onExpire).toHaveBeenCalledTimes(1)
  })
})
