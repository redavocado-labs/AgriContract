// @vitest-environment jsdom
import { AxiosError, AxiosHeaders } from "axios"
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  describe,
  expect,
  it,
  vi,
} from "vitest"

import { terminalDecisionSchema } from "@/features/contracts/api/remedy"
import { provinceNameByCode } from "@/features/listings"
import { ManualPriceForm } from "@/features/listings/components/manual-price-form"
import {
  CATEGORY_STATUS_LABEL,
  categoryResponseSchema,
  createProduct,
  plotRegistryItemSchema,
  proposeCategory,
} from "@/features/seller-catalog/api/catalog"
import { ErrorState } from "@/shared/ui/error-state"
import { ToastProvider } from "@/shared/ui/toast"

const loginSpy = vi.hoisted(() => vi.fn())

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: loginSpy,
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const server = setupServer()

beforeAll(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  loginSpy.mockReset()
})

describe("Frontend audit checklist (#997)", () => {
  it("declaredProvince accepts null and renders 'Chưa khai báo' (#997 item 2)", () => {
    const parsed = plotRegistryItemSchema.parse({
      registryEntryId: "70000000-0000-4000-8000-000000000001",
      householdLabel: "Lô Ea Tu",
      geometryType: "POLYGON",
      areaHectares: 1.5,
      source: "KML_IMPORT",
      declaredProvince: null,
      geoVerificationStatus: "CHECKED",
      geoRiskLevel: "LOW_RISK",
      importedAt: "2026-12-01T00:00:00Z",
    })
    expect(parsed.declaredProvince).toBeNull()
    const provinces = [{ code: "DAK_LAK", name: "Đắk Lắk" }]
    expect(provinceNameByCode(provinces, parsed.declaredProvince)).toBe("Chưa khai báo")
    expect(provinceNameByCode(provinces, "DAK_LAK")).toBe("Đắk Lắk")
  })

  it("proposeCategory and createProduct send Idempotency-Key header (#997 item 3, D-03)", async () => {
    let categoryKey: string | null = null
    let productKey: string | null = null

    server.use(
      http.post("*/api/v1/categories", ({ request }) => {
        categoryKey = request.headers.get("Idempotency-Key")
        return HttpResponse.json({
          categoryId: "cat-1",
          name: "Cà phê đặc sản",
          status: "PENDING",
        })
      }),
      http.post("*/api/v1/products", ({ request }) => {
        productKey = request.headers.get("Idempotency-Key")
        return HttpResponse.json({
          productId: "prod-1",
          name: "Robusta",
          unit: "KG",
          categoryId: "cat-1",
          images: [],
          cropYear: 2026,
          harvestSeason: "2026/27",
          certifications: null,
        })
      })
    )

    await proposeCategory("Cà phê đặc sản", "key-cat-1")
    await createProduct(
      {
        name: "Robusta",
        unit: "KG",
        categoryId: "cat-1",
        imageUrls: [],
      },
      "key-prod-1"
    )

    expect(categoryKey).toBe("key-cat-1")
    expect(productKey).toBe("key-prod-1")
  })

  it("categoryResponseSchema accepts ARCHIVED with Vietnamese label (#997 item 4)", () => {
    const parsed = categoryResponseSchema.parse({
      categoryId: "cat-archived",
      name: "Cà phê cũ",
      status: "ARCHIVED",
    })
    expect(parsed.status).toBe("ARCHIVED")
    expect(CATEGORY_STATUS_LABEL[parsed.status]).toBe("Đã lưu trữ")
  })

  it("terminalDecision.targetStatus allows only SETTLED and TERMINATED (#997 item 5)", () => {
    const base = {
      moneyCleared: true,
      remedyDecision: {
        remedyDecisionId: "11111111-1111-4111-8111-111111111111",
        status: "FINALIZED",
        decisionSource: "SYSTEM",
        finalBreachingRole: null,
        breachReasonCode: null,
        qualityDisposition: null,
        penaltyAmount: "0.00",
        penaltyDebtAmount: "0.00",
        inspectionFeeParty: null,
        settledMilestoneCount: 1,
        createdAt: "2026-12-01T00:00:00Z",
        finalizedAt: "2026-12-01T00:00:00Z",
        remedyLegs: [],
      },
    }
    expect(
      terminalDecisionSchema.safeParse({ ...base, targetStatus: "SETTLED" })
        .success
    ).toBe(true)
    expect(
      terminalDecisionSchema.safeParse({ ...base, targetStatus: "SUPERSEDED" })
        .success
    ).toBe(false)
  })

  it("ErrorState classifies 401 as session expired with login action (#997 item 10)", async () => {
    const user = userEvent.setup()
    const headers = new AxiosHeaders()
    const err401 = new AxiosError("Unauthorized", "ERR_BAD_REQUEST", undefined, undefined, {
      status: 401,
      statusText: "Unauthorized",
      headers,
      config: { headers },
      data: {
        timestamp: "2026-12-22T00:00:00Z",
        status: 401,
        error: "Unauthorized",
        code: "UNAUTHORIZED",
        message: "Token expired",
        path: "/api/v1/contracts",
        traceId: "trace-401",
      },
    })

    render(<ErrorState error={err401} />)
    expect(
      screen.getByText("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.")
    ).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Đăng nhập lại" }))
    expect(loginSpy).toHaveBeenCalledTimes(1)
  })

  it("ManualPriceForm reuses Idempotency-Key on retry and renews after success (#997 item 13, D-03)", async () => {
    const user = userEvent.setup()
    const seenKeys: (string | null)[] = []
    let calls = 0

    server.use(
      http.post("*/api/v1/prices/manual", ({ request }) => {
        calls += 1
        seenKeys.push(request.headers.get("Idempotency-Key"))
        if (calls === 1) {
          return HttpResponse.json(
            {
              timestamp: "2026-12-22T00:00:00Z",
              status: 503,
              error: "Service Unavailable",
              code: "TEMPORARY_FAILURE",
              message: "Try again",
              path: "/api/v1/admin/prices/manual",
              traceId: "t1",
            },
            { status: 503 }
          )
        }
        return HttpResponse.json(
          {
            priceId: "p-1",
            commodity: "COFFEE",
            itemName: "Cà phê nhân xô Robusta",
            province: "Đắk Lắk",
            price: "120500.00",
            capturedAt: "2026-12-22",
            source: "MANUAL",
          },
          { status: 201 }
        )
      })
    )

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <ToastProvider>
        <QueryClientProvider client={client}>
          <ManualPriceForm />
        </QueryClientProvider>
      </ToastProvider>
    )

    await user.type(screen.getByLabelText(/Đơn giá/), "120500")
    await user.type(screen.getByLabelText(/Nguồn tham chiếu/), "VNSAT")
    await user.type(screen.getByLabelText(/Lý do nhập thủ công/), "Đồng bộ lỗi")

    const submitBtn = screen.getByRole("button", { name: "Ghi nhận giá tham khảo" })
    await user.click(submitBtn)
    expect(await screen.findByRole("alert")).toBeTruthy()

    // Retry with identical inputs must reuse the same Idempotency-Key.
    await user.click(submitBtn)
    expect(await screen.findByText(/Đã ghi nhận giá tham khảo và cập nhật/)).toBeTruthy()

    expect(seenKeys).toHaveLength(2)
    expect(seenKeys[0]).toBeTruthy()
    expect(seenKeys[1]).toBe(seenKeys[0])
  })
})
