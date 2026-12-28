// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import {
  afterAll,
  afterEach,
  beforeAll,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import { AuditExportModal } from "@/features/audit/components/audit-export-modal"
import { auditExportIctRange } from "@/features/audit/lib/export-range"
import { capabilities } from "@/features/contracts/api/capabilities"
import { createContract } from "@/features/contracts/api/contracts"
import {
  contractListDatesToExportInstants,
  exportMyContractsCsv,
} from "@/features/contracts/api/exports"
import { ContractDetailOverviewTab } from "@/features/contracts/components/contract-detail-overview-tab"
import { ContractDetailSignTab } from "@/features/contracts/components/contract-detail-sign-tab"
import { CreateContractFinancialSection } from "@/features/contracts/components/create-contract-financial-section"
import type { Contract } from "@/features/contracts/types/contract"
import { ContractsPage } from "@/routes/contracts-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"
import { useForm } from "react-hook-form"
import { offerDefaults, type OfferValues } from "@/features/contracts/schemas/offer"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const sampleContractPayload = {
  contractId: "11111111-1111-4111-8111-111111111111",
  listingId: "22222222-2222-4222-8222-222222222222",
  buyerId: "00000000-0000-4000-8000-000000000001",
  sellerId: "00000000-0000-4000-8000-000000000002",
  buyerOrgName: "Công ty Rang Xay Đà Lạt",
  sellerOrgName: "HTX Cà phê Ea Tu",
  productName: "Cà phê Robusta chế biến ướt",
  status: "OFFERED",
  offerExpiresAt: "2026-12-30T10:00:00Z",
  terms: {
    agreedPrice: 95000,
    totalQuantity: 1000,
    totalContractValue: 95000000,
    depositPercentage: 0.2,
  },
  signedContentHash:
    "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
}

const server = setupServer()

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
  if (!URL.createObjectURL) {
    URL.createObjectURL = vi.fn(() => "blob:mock")
  }
  if (!URL.revokeObjectURL) {
    URL.revokeObjectURL = vi.fn()
  }
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

function renderContractsPage(initialEntry = "/contracts") {
  useAuthStore.setState({
    authenticated: true,
    userId: "00000000-0000-4000-8000-000000000001",
    roles: ["BUYER", "SELLER"],
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route path="/contracts" element={<ContractsPage />} />
            <Route path="/contracts/new" element={<div>new</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

function FinancialSectionHarness() {
  const form = useForm<OfferValues>({
    defaultValues: offerDefaults({
      askingUnitPrice: "95000.00",
      minOrderQuantity: 1000,
    }),
  })
  return (
    <CreateContractFinancialSection
      register={form.register}
      control={form.control}
      errors={form.formState.errors}
      depositRate="0.2"
      minOrderQuantity={1000}
    />
  )
}

function sampleContract(status: Contract["status"]): Contract {
  return {
    id: "11111111-1111-4111-8111-111111111111",
    buyerId: "00000000-0000-4000-8000-000000000001",
    sellerId: "00000000-0000-4000-8000-000000000002",
    buyerName: "Công ty Rang Xay Đà Lạt",
    sellerName: "HTX Cà phê Ea Tu",
    status,
    offerExpiresAt: "2026-12-30T10:00:00Z",
    hash: "abcdef0123456789",
    terms: {
      totalContractValue: 95000000,
      agreedPrice: 95000,
      totalQuantity: 1000,
    },
    createdAt: "2026-12-20T03:00:00Z",
    updatedAt: "2026-12-20T03:00:00Z",
  }
}

describe("Part E — contract list filters, exports, and offer validity", () => {
  it("converts inclusive calendar dates to ICT export instants with exclusive next-day end", () => {
    expect(
      contractListDatesToExportInstants({
        from: "2026-11-01",
        to: "2026-11-30",
      })
    ).toEqual({
      from: "2026-11-01T00:00:00+07:00",
      to: "2026-12-01T00:00:00+07:00",
    })
    expect(
      contractListDatesToExportInstants({
        from: "2026-12-31",
        to: "2026-12-31",
      })
    ).toEqual({
      from: "2026-12-31T00:00:00+07:00",
      to: "2027-01-01T00:00:00+07:00",
    })
    expect(contractListDatesToExportInstants({})).toEqual({
      from: undefined,
      to: undefined,
    })
  })

  it("sends all server filters on /contracts, resets page to 0 on change, and exports with exact filters", async () => {
    const listRequests: URLSearchParams[] = []
    const exportRequests: URLSearchParams[] = []

    server.use(
      http.get("*/api/v1/contracts", ({ request }) => {
        const url = new URL(request.url)
        listRequests.push(url.searchParams)
        return HttpResponse.json({
          content: [sampleContractPayload],
          page: Number(url.searchParams.get("page") ?? "0"),
          size: 20,
          totalElements: 42,
          totalPages: 3,
          first: true,
          last: false,
        })
      }),
      http.get("*/api/v1/contracts/export", ({ request }) => {
        const url = new URL(request.url)
        exportRequests.push(url.searchParams)
        return new HttpResponse("\uFEFFid,status\n1,OFFERED\n", {
          headers: { "Content-Type": "text/csv;charset=utf-8" },
        })
      }),
      http.get("*/api/v1/notifications/mine", () =>
        HttpResponse.json({
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
        })
      ),
      http.get("*/api/v1/users/me", () =>
        HttpResponse.json({
          userId: "00000000-0000-4000-8000-000000000001",
          fullName: "Nguyễn Văn A",
          email: "buyer@example.com",
          roles: ["BUYER", "SELLER"],
          kycStatus: "VERIFIED",
        })
      ),
      http.get("*/api/v1/notifications/unread-count", () =>
        HttpResponse.json({ unreadCount: 0 })
      )
    )

    const user = userEvent.setup()
    renderContractsPage(
      "/contracts?role=BUYER&status=OFFERED&q=Ea+Tu&needsMySignature=true&from=2026-11-01&to=2026-11-30&page=1"
    )

    expect(
      await screen.findByText("42 hợp đồng phù hợp")
    ).toBeTruthy()
    expect(
      screen.getByPlaceholderText("Tìm theo tên hàng hoặc tên đối tác")
    ).toBeTruthy()

    const initial = listRequests[0]
    expect(initial?.get("role")).toBe("BUYER")
    expect(initial?.get("status")).toBe("OFFERED")
    expect(initial?.get("q")).toBe("Ea Tu")
    expect(initial?.get("needsMySignature")).toBe("true")
    expect(initial?.get("from")).toBe("2026-11-01")
    expect(initial?.get("to")).toBe("2026-11-30")
    expect(initial?.get("page")).toBe("1")

    await user.click(screen.getByRole("button", { name: "Xuất CSV" }))
    await waitFor(() => {
      expect(exportRequests.length).toBe(1)
    })
    const exported = exportRequests[0]
    expect(exported?.get("role")).toBe("BUYER")
    expect(exported?.get("status")).toBe("OFFERED")
    expect(exported?.get("q")).toBe("Ea Tu")
    expect(exported?.get("needsMySignature")).toBe("true")
    expect(exported?.get("from")).toBe("2026-11-01T00:00:00+07:00")
    expect(exported?.get("to")).toBe("2026-12-01T00:00:00+07:00")

    // Changing search resets page back to 0 and sends new q after debounce.
    const search = screen.getByPlaceholderText(
      "Tìm theo tên hàng hoặc tên đối tác"
    )
    await user.clear(search)
    await user.type(search, "Robusta")
    await waitFor(
      () => {
        const last = listRequests[listRequests.length - 1]
        expect(last?.get("q")).toBe("Robusta")
        expect(last?.get("page")).toBe("0")
      },
      { timeout: 1500 }
    )
  })

  it("omits blank q when exporting contracts CSV directly", async () => {
    let seen: URLSearchParams | null = null
    server.use(
      http.get("*/api/v1/contracts/export", ({ request }) => {
        seen = new URL(request.url).searchParams
        return new HttpResponse("\uFEFFid\n", {
          headers: { "Content-Type": "text/csv;charset=utf-8" },
        })
      })
    )

    await exportMyContractsCsv({
      role: "SELLER",
      q: "   ",
      needsMySignature: false,
      from: "2026-12-01",
      to: "2026-12-05",
    })

    expect(seen).not.toBeNull()
    expect(seen!.get("role")).toBe("SELLER")
    expect(seen!.has("q")).toBe(false)
    expect(seen!.has("needsMySignature")).toBe(false)
    expect(seen!.get("from")).toBe("2026-12-01T00:00:00+07:00")
    expect(seen!.get("to")).toBe("2026-12-06T00:00:00+07:00")
  })

  it("enforces the 31-day ICT audit CSV limit at both edges and sends subjectType + optional open contract", async () => {
    const okRange = auditExportIctRange("2026-11-01", "2026-12-01")
    expect(okRange).toEqual({
      from: "2026-11-01T00:00:00+07:00",
      to: "2026-12-02T00:00:00+07:00",
      days: 31,
    })

    const overRange = auditExportIctRange("2026-11-01", "2026-12-02")
    expect(overRange).toEqual({ error: "Mỗi lần xuất tối đa 31 ngày." })

    const calls: URLSearchParams[] = []
    server.use(
      http.get("*/api/v1/admin/audit/export", ({ request }) => {
        calls.push(new URL(request.url).searchParams)
        return new HttpResponse("\uFEFFeventId\n", {
          headers: { "Content-Type": "text/csv;charset=utf-8" },
        })
      })
    )

    const user = userEvent.setup()
    const client = new QueryClient()
    render(
      <ToastProvider>
        <QueryClientProvider client={client}>
          <AuditExportModal
            open
            onOpenChange={vi.fn()}
            subjectType="CONTRACT"
            openContractId="11111111-1111-4111-8111-111111111111"
          />
        </QueryClientProvider>
      </ToastProvider>
    )

    // No free-text UUID input.
    expect(screen.queryByPlaceholderText(/00000000/)).toBeNull()

    // 32 days rejected before hitting network.
    fireEvent.change(screen.getByLabelText("Từ ngày"), {
      target: { value: "2026-11-01" },
    })
    fireEvent.change(screen.getByLabelText("Đến ngày"), {
      target: { value: "2026-12-02" },
    })
    await user.click(screen.getByRole("button", { name: "Tải tệp CSV" }))
    expect(await screen.findByText("Mỗi lần xuất tối đa 31 ngày.")).toBeTruthy()
    expect(calls.length).toBe(0)

    // 31 days accepted with subjectType and checked openContractId.
    fireEvent.change(screen.getByLabelText("Đến ngày"), {
      target: { value: "2026-12-01" },
    })
    await user.click(
      screen.getByRole("checkbox", { name: /Chỉ xuất hợp đồng đang mở/i })
    )
    await user.click(screen.getByRole("button", { name: "Tải tệp CSV" }))

    await waitFor(() => {
      expect(calls.length).toBe(1)
    })
    expect(calls[0]?.get("subjectType")).toBe("CONTRACT")
    expect(calls[0]?.get("contractId")).toBe(
      "11111111-1111-4111-8111-111111111111"
    )
    expect(calls[0]?.get("from")).toBe("2026-11-01T00:00:00+07:00")
    expect(calls[0]?.get("to")).toBe("2026-12-02T00:00:00+07:00")
  })

  it("enables offerValidityBusinessDays with the required hint, sends it in createContract, and gates offerExpiresAt to OFFERED/NEGOTIATING", async () => {
    expect(capabilities.offerValidity.enabled).toBe(true)

    let postedBody: Record<string, unknown> | null = null
    server.use(
      http.get("*/api/v1/users/me", () =>
        HttpResponse.json({
          userId: "00000000-0000-4000-8000-000000000001",
          fullName: "Nguyễn Văn A",
          email: "buyer@example.com",
          roles: ["BUYER", "SELLER"],
          kycStatus: "VERIFIED",
        })
      ),
      http.post("*/api/v1/contracts", async ({ request }) => {
        postedBody = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(sampleContractPayload, { status: 201 })
      })
    )

    render(<FinancialSectionHarness />)
    expect(
      screen.getByText(
        "Hết thời hạn mà chưa đủ hai chữ ký, đề nghị tự hết hiệu lực. Mỗi lần sửa điều khoản, thời hạn tính lại từ đầu."
      )
    ).toBeTruthy()

    await createContract(
      {
        listingId: "22222222-2222-4222-8222-222222222222",
        listingVersionToken: "v1-token",
        offerValidityBusinessDays: 4,
        terms: {
          agreedPrice: "95000.00",
          buyerDepositRate: "0.20",
        },
      },
      "idem-offer-validity",
      "00000000-0000-4000-8000-000000000001"
    )

    expect(postedBody?.offerValidityBusinessDays).toBe(4)

    cleanup()
    const offered = sampleContract("OFFERED")
    const active = sampleContract("ACTIVE")
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })

    const { rerender } = render(
      <ToastProvider>
        <QueryClientProvider client={queryClient}>
          <ContractDetailOverviewTab
            contract={{ ...offered, milestones: [] }}
            milestoneCount={1}
            totalQuantity={1000}
            unitPrice="95000.00"
            totalValue={95000000}
            changed={false}
            activationCheck={null}
            renderMilestones={() => null}
          />
        </QueryClientProvider>
      </ToastProvider>
    )
    expect(screen.getByText("Hạn hiệu lực đề nghị")).toBeTruthy()

    rerender(
      <ToastProvider>
        <QueryClientProvider client={queryClient}>
          <ContractDetailOverviewTab
            contract={{ ...active, milestones: [] }}
            milestoneCount={1}
            totalQuantity={1000}
            unitPrice="95000.00"
            totalValue={95000000}
            changed={false}
            activationCheck={null}
            renderMilestones={() => null}
          />
        </QueryClientProvider>
      </ToastProvider>
    )
    expect(screen.queryByText("Hạn hiệu lực đề nghị")).toBeNull()

    cleanup()
    render(
      <ToastProvider>
        <QueryClientProvider client={queryClient}>
          <ContractDetailSignTab
            contract={{ ...offered, milestones: [] }}
            milestoneCount={1}
            totalQuantity={1000}
            unitPrice="95000.00"
            totalValue={95000000}
            canNegotiate={false}
            onViewTerms={vi.fn()}
          />
        </QueryClientProvider>
      </ToastProvider>
    )
    expect(screen.getByText("Hạn hiệu lực đề nghị")).toBeTruthy()
  })
})
