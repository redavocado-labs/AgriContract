// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { RequireRole } from "@/features/auth/components/auth-guards"
import { SellerPlotsPage } from "@/routes/seller-plots-page"
import { SellerListingsPage } from "@/routes/seller-listings-page"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const stub = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
}))

vi.mock("@/shared/api/client", () => ({
  newIdempotencyKey: () => "11111111-1111-4111-8111-111111111111",
  apiClient: {
    get: stub.get,
    post: stub.post,
    put: stub.put,
  },
}))
vi.mock("@/features/contracts/components/contracts-layout", () => ({
  ContractsLayout: ({ children }: { children: React.ReactNode }) => (
    <>{children}</>
  ),
}))

function show(path: "/seller/plots" | "/seller/listings") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route element={<RequireRole roles={["SELLER"]} />}>
              <Route path="/seller/plots" element={<SellerPlotsPage />} />
              <Route path="/seller/listings" element={<SellerListingsPage />} />
            </Route>
            <Route path="*" element={<p>other page</p>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

beforeEach(() => {
  stub.get.mockReset()
  stub.post.mockReset()
  stub.put.mockReset()
  useAuthStore.setState({
    authenticated: true,
    userId: "seller-1",
    roles: ["SELLER"],
    status: "ready",
  })
})
afterEach(cleanup)

describe("Seller plots & catalog (BF-02)", () => {
  it("blocks BUYER from seller plots", () => {
    useAuthStore.setState({
      authenticated: true,
      userId: "buyer-1",
      roles: ["BUYER"],
      status: "ready",
    })
    show("/seller/plots")
    expect(screen.getByText(/chưa có vai trò phù hợp/i)).toBeTruthy()
    expect(stub.get).not.toHaveBeenCalled()
  })

  it("imports KML and shows per-placemark rejection reasons", async () => {
    const user = userEvent.setup()
    stub.get.mockResolvedValue({
      data: {
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
      },
    })
    stub.post.mockResolvedValue({
      data: {
        created: [
          {
            registryEntryId: "plot-1",
            householdLabel: "Hộ A",
            geometryType: "POLYGON",
            areaHectares: 2.5,
            source: "KML",
            declaredProvince: "DAK_LAK",
            geoVerificationStatus: "CHECKED",
            geoRiskLevel: "LOW_RISK",
            importedAt: "2026-11-29T00:00:00Z",
          },
        ],
        updated: [],
        rejected: [
          { placemark: "Lô lỗi 2", reason: "Đa giác chưa khép kín" },
        ],
      },
    })

    show("/seller/plots")
    await user.type(
      screen.getByLabelText("Nội dung KML"),
      "<kml><Placemark/></kml>"
    )
    await user.click(
      screen.getByRole("button", { name: "Nhập lô đất từ KML" })
    )

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/plots",
        "<kml><Placemark/></kml>",
        expect.objectContaining({
          params: { declaredProvince: "DAK_LAK" },
        })
      )
    })
    expect(await screen.findByText(/Đa giác chưa khép kín/)).toBeTruthy()
  })

  it("creates product and listing using approved category and checked plot", async () => {
    const user = userEvent.setup()
    stub.get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/categories") {
        return {
          data: [
            {
              categoryId: "cat-1",
              name: "Cà phê Robusta",
              commodity: "COFFEE",
            },
          ],
        }
      }
      if (url === "/api/v1/plots") {
        return {
          data: {
            content: [
              {
                registryEntryId: "plot-checked-1",
                householdLabel: "Hộ A",
                geometryType: "POLYGON",
                areaHectares: 3.1,
                source: "KML",
                declaredProvince: "DAK_LAK",
                geoVerificationStatus: "CHECKED",
                geoRiskLevel: "LOW_RISK",
                importedAt: "2026-11-29T00:00:00Z",
              },
            ],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
          },
        }
      }
      if (url === "/api/v1/listings/seller") {
        return {
          data: {
            content: [],
            page: 0,
            totalPages: 0,
            totalElements: 0,
          },
        }
      }
      throw new Error(`Unexpected GET ${url}`)
    })
    stub.post.mockImplementation(async (url: string) => {
      if (url === "/api/v1/products") {
        return {
          data: {
            productId: "prod-1",
            name: "Robusta S18",
            unit: "KG",
            categoryId: "cat-1",
            images: ["https://example.com/coffee.jpg"],
            cropYear: 2026,
            harvestSeason: "Vụ mùa",
            certifications: ["EUDR"],
          },
        }
      }
      if (url === "/api/v1/listings") {
        return {
          data: {
            listingId: "list-1",
            sellerId: "seller-1",
            productId: "prod-1",
            productName: "Robusta S18",
            unitOfMeasure: "KG",
            offeredQuantity: 5000,
            quantityAvailable: 5000,
            minOrderQuantity: 1000,
            askingUnitPrice: "65000.00",
            status: "AVAILABLE",
            listingVersionToken: "tok-1",
            registryEntryIds: ["plot-checked-1"],
          },
        }
      }
      throw new Error(`Unexpected POST ${url}`)
    })

    show("/seller/listings")

    await user.type(await screen.findByLabelText(/Tên sản phẩm/), "Robusta S18")
    await user.click(screen.getByRole("button", { name: "Tạo sản phẩm" }))
    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/products",
        expect.objectContaining({
          name: "Robusta S18",
          categoryId: "cat-1",
        })
      )
    })

    await user.type(screen.getByLabelText(/Tổng khối lượng chào bán/), "5000")
    await user.type(screen.getByLabelText(/Khối lượng tối thiểu/), "1000")
    await user.type(screen.getByLabelText(/Đơn giá chào bán/), "65000")
    await user.click(screen.getByRole("checkbox", { name: /Hộ A/ }))
    await user.click(screen.getByRole("button", { name: "Đăng nguồn hàng" }))

    await waitFor(() => {
      expect(stub.post).toHaveBeenCalledWith(
        "/api/v1/listings",
        expect.objectContaining({
          productId: "prod-1",
          askingUnitPrice: "65000.00",
          registryEntryIds: ["plot-checked-1"],
        }),
        expect.any(Object)
      )
    })
  })
})
