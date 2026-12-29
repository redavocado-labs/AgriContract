// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import { afterEach, describe, expect, it } from "vitest"

import { isAppPath, PageLoading } from "@/shared/layout"

afterEach(cleanup)

describe("PageLoading", () => {
  it("picks the side-menu frame only for app pages", () => {
    for (const path of ["/contracts", "/contracts/1", "/workspace/rfq", "/account"])
      expect(isAppPath(path)).toBe(true)
    for (const path of ["/", "/listings/1", "/prices", "/login", "/accounting"])
      expect(isAppPath(path)).toBe(false)
  })

  it("announces what is loading", () => {
    render(<PageLoading label="Đang tải trang…" shell="app" />)
    expect(screen.getByRole("status").textContent).toContain("Đang tải trang…")
  })
})
