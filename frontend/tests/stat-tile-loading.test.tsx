// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react"
import { afterEach, expect, it } from "vitest"

import { StatTile } from "@/shared/ui/stat-tile"

afterEach(cleanup)

it("shows no number or note while loading", () => {
  const { container, rerender } = render(
    <StatTile label="Cần xem & ký" value="0" note="Không có hợp đồng chờ ký" loading />
  )
  expect(container.textContent).toBe("Cần xem & ký")
  expect(container.querySelectorAll('[data-slot="skeleton"]')).toHaveLength(2)

  rerender(<StatTile label="Cần xem & ký" value="0" note="Không có hợp đồng chờ ký" />)
  expect(container.textContent).toBe("Cần xem & ký0Không có hợp đồng chờ ký")
})
