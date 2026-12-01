// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"

import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"

afterEach(cleanup)

describe("G3.1 PageHeader, ErrorState, StatTile", () => {
  it("renders PageHeader with crumbs, badges, title, subtitle, and primary action", () => {
    render(
      <MemoryRouter>
        <PageHeader
          crumbs={[
            { label: "Hợp đồng", to: "/contracts" },
            { label: "HĐ-0142", mono: true },
          ]}
          badges={[<StatusBadge key="1" variant="locked">Tiền đã khoá</StatusBadge>]}
          title="Chi tiết hợp đồng"
          subtitle="Robusta Buôn Hồ · 12.000 kg"
          action={<Button>Ký hợp đồng</Button>}
        />
      </MemoryRouter>
    )

    expect(screen.getByRole("link", { name: "Hợp đồng" })).toBeTruthy()
    expect(screen.getByText("Tiền đã khoá")).toBeTruthy()
    expect(screen.getByRole("heading", { name: "Chi tiết hợp đồng" })).toBeTruthy()
    expect(screen.getByText("Robusta Buôn Hồ · 12.000 kg")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Ký hợp đồng" })).toBeTruthy()
  })

  it("renders ErrorState with retry on generic error and lock view on 403", () => {
    const onRetry = vi.fn()
    const { rerender } = render(
      <ErrorState
        error={new Error("offline")}
        title="Chưa tải được dữ liệu"
        onRetry={onRetry}
      />
    )

    expect(screen.getByText("Chưa tải được dữ liệu")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Thử lại" }))
    expect(onRetry).toHaveBeenCalledTimes(1)

    const forbidden = {
      isAxiosError: true,
      response: {
        status: 403,
        data: {
          timestamp: "2026-12-01T00:00:00Z",
          status: 403,
          error: "Forbidden",
          code: "FORBIDDEN",
          message: "Denied",
          path: "/api/v1/test",
          traceId: "t-1",
        },
      },
    }
    rerender(
      <ErrorState
        error={forbidden}
        forbiddenTitle="Không có quyền truy cập"
        onRetry={onRetry}
      />
    )
    expect(screen.getByText("Không có quyền truy cập")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })

  it("renders StatTile with nowrap value and optional note", () => {
    const { container } = render(
      <StatTile label="Điểm uy tín" value="92/100" note="12 hợp đồng hoàn tất" tone="primary" />
    )

    expect(screen.getByText("Điểm uy tín")).toBeTruthy()
    expect(screen.getByText("92/100")).toBeTruthy()
    expect(screen.getByText("12 hợp đồng hoàn tất")).toBeTruthy()
    expect(container.querySelector(".whitespace-nowrap")).toBeTruthy()
  })
})
