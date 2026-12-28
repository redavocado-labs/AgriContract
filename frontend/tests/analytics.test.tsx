// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { formatRate, formatSignedVnd, parseMonthInput, parseYearInput } from "@/features/analytics/lib/format"
import { AdminAnalyticsPage } from "@/routes/admin-analytics-page"
import { useAuthStore } from "@/shared/auth/auth-store"

const stub = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => crypto.randomUUID(),
  apiClient: { get: stub.get },
}))
vi.mock("@/routes/layouts/app-page-shell", () => ({
  AppPageShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}))

function show(path = "/admin/analytics") {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<RequireRole roles={["ADMIN"]} />}>
            <Route path="/admin/analytics" element={<AdminAnalyticsPage />} />
          </Route>
          <Route path="*" element={<p>other page</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

const terminations = {
  year: 2026,
  withdrawnOffers: 3,
  data: [
    {
      commodity: "COFFEE",
      totalSettled: 120,
      sellerBreaches: 9,
      buyerBreaches: 4,
      mutualExits: 6,
      noFaultExits: 2,
      sellerBreachRate: 0.0677,
      buyerBreachRate: 0.0301,
    },
  ],
}

beforeEach(() => {
  stub.get.mockReset()
  useAuthStore.setState({ authenticated: true, userId: "admin-1", roles: ["ADMIN"], status: "ready" })
})
afterEach(cleanup)

describe("AdminAnalyticsPage (UC53)", () => {
  it("shows the termination report of the current year with rates and withdrawn offers apart", async () => {
    stub.get.mockResolvedValueOnce({ data: terminations })
    show()
    expect((await screen.findAllByText("Cà phê")).length).toBeGreaterThan(0)
    expect(screen.getByText("6,77 %")).toBeTruthy()
    expect(screen.getByText("3,01 %")).toBeTruthy()
    expect(screen.getByText("3")).toBeTruthy()
    expect(stub.get).toHaveBeenCalledWith("/api/v1/analytics/terminations", {
      params: { year: new Date().getFullYear() },
      signal: expect.anything(),
    })
  })

  it("reloads for another year and shows MSG36 when the year has no data", async () => {
    stub.get.mockResolvedValueOnce({ data: terminations }).mockResolvedValueOnce({ data: { year: 2024, withdrawnOffers: 0, data: [] } })
    show()
    await screen.findAllByText("Cà phê")
    const input = screen.getByLabelText(/Năm/)
    await userEvent.clear(input)
    await userEvent.type(input, "2024")
    expect(await screen.findByText("Không có dữ liệu khớp bộ lọc.")).toBeTruthy()
    expect(stub.get).toHaveBeenLastCalledWith("/api/v1/analytics/terminations", { params: { year: 2024 }, signal: expect.anything() })
  })

  it("does not request a report for an invalid year", async () => {
    stub.get.mockResolvedValue({ data: terminations })
    show()
    await screen.findAllByText("Cà phê")
    const calls = stub.get.mock.calls.length
    const input = screen.getByLabelText(/Năm/)
    await userEvent.clear(input)
    await userEvent.type(input, "199")
    expect(await screen.findByText("Nhập năm gồm 4 chữ số, từ 2000 đến 2100.")).toBeTruthy()
    expect(stub.get.mock.calls.length).toBe(calls)
  })

  it("escrow tab shows exact money and the efficiency rate", async () => {
    stub.get.mockResolvedValueOnce({
      data: {
        month: "2026-10",
        metrics: {
          milestoneCount: 2,
          totalLockedVolume: "5000000000.00",
          totalActualDisbursed: "4850000000.00",
          totalShortfallDelta: "150000000.00",
          escrowEfficiencyRate: 0.97,
          forceMajeureImpact: "50000000.00",
        },
      },
    })
    show("/admin/analytics?tab=escrow")
    expect(await screen.findByText("5.000.000.000,00 ₫")).toBeTruthy()
    expect(screen.getByText("97 %")).toBeTruthy()
    expect(screen.getByText("50.000.000,00 ₫")).toBeTruthy()
  })

  it("force majeure tab shows months, peaks and commodities", async () => {
    stub.get.mockResolvedValueOnce({
      data: {
        year: 2026,
        totalIncidents: 3,
        byCommodity: { COFFEE: 3 },
        byMonth: [
          { month: "2026-09", incidents: 2 },
          { month: "2026-10", incidents: 1 },
        ],
        peakMonths: ["2026-09"],
      },
    })
    show("/admin/analytics?tab=force-majeure")
    const chart = await screen.findByRole("group", { name: "Số đợt bất khả kháng theo tháng" })
    expect(chart.textContent).toContain("09/2026")
    expect(chart.textContent).toContain("10/2026")
    expect(screen.getAllByText("09/2026").length).toBe(2) // the bar and the peak month card
  })

  it("a 403 from the service shows the ADMIN-only message", async () => {
    stub.get.mockRejectedValueOnce(
      Object.assign(new Error("Forbidden"), {
        isAxiosError: true,
        response: { status: 403, data: { status: 403, code: "FORBIDDEN", message: "x" } },
      })
    )
    show()
    expect(await screen.findByText("Chỉ Quản trị viên được xem báo cáo phân tích.")).toBeTruthy()
  })

  it("a non-ADMIN never reaches the page or calls the API", async () => {
    useAuthStore.setState({ roles: ["OPERATOR"] })
    show()
    expect(screen.queryByText("Chấm dứt theo ngành hàng")).toBeNull()
    expect(stub.get).not.toHaveBeenCalled()
  })
})

describe("analytics formatting", () => {
  it("rates, signed money and inputs", () => {
    expect(formatRate(null)).toBe("—")
    expect(formatRate(0.0677)).toBe("6,77 %")
    expect(formatRate(1)).toBe("100 %")
    expect(formatSignedVnd("-1000.00")).toBe("−1.000,00 ₫")
    expect(parseYearInput("2026")).toBe(2026)
    expect(parseYearInput("1999")).toBeNull()
    expect(parseMonthInput("2026-13")).toBeNull()
    expect(parseMonthInput("2026-02")).toBe("2026-02")
  })
})
