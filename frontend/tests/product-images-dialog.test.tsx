// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { afterAll, afterEach, beforeAll, beforeEach, expect, it, vi } from "vitest"

import type { SellerListing } from "@/features/seller-catalog/api/catalog"
import { ProductImagesDialog } from "@/features/seller-catalog/components/product-images-dialog"
import { ToastProvider } from "@/shared/ui/toast"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
  vi.stubEnv("VITE_MOCK_API", "")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

const product = {
  productId: "prod-1",
  name: "Robusta S18",
  unit: "kg",
  categoryId: "cat-1",
  images: ["https://cdn.test/old.jpg"],
  cropYear: 2026,
  harvestSeason: null,
  certifications: ["4C"],
}

const puts: { key: string | null; body: unknown }[] = []
let answer: () => Response

const server = setupServer(
  http.get("*/api/v1/products/prod-1", () => HttpResponse.json(product)),
  http.put("*/api/v1/products/prod-1", async ({ request }) => {
    puts.push({
      key: request.headers.get("Idempotency-Key"),
      body: await request.json(),
    })
    return answer()
  })
)

beforeAll(() => server.listen({ onUnhandledRequest: "error" }))
afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})
beforeEach(() => {
  puts.length = 0
  answer = () => HttpResponse.json(product)
})
afterEach(cleanup)

function renderDialog() {
  const onOpenChange = vi.fn()
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ToastProvider>
        <ProductImagesDialog
          open
          onOpenChange={onOpenChange}
          listings={[
            { productId: "prod-1", productName: "Robusta S18" } as SellerListing,
          ]}
        />
      </ToastProvider>
    </QueryClientProvider>
  )
  return onOpenChange
}

const errorBody = (status: number, code: string) =>
  HttpResponse.json(
    {
      timestamp: "2026-12-30T00:00:00Z",
      status,
      error: "error",
      code,
      message: code,
      path: "/api/v1/products/prod-1",
      traceId: "trace-1",
    },
    { status }
  )

const save = () => screen.getByRole("button", { name: "Lưu ảnh sản phẩm" })

it("replaces the images through updateProduct and keeps the other fields (#913)", async () => {
  const onOpenChange = renderDialog()
  await userEvent.type(
    screen.getByLabelText(/Đường dẫn ảnh/),
    "https://cdn.test/new.jpg"
  )
  await userEvent.click(save())

  await vi.waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false))
  expect(puts).toHaveLength(1)
  expect(puts[0]?.key).toBeTruthy()
  expect(puts[0]?.body).toEqual({
    name: "Robusta S18",
    unit: "kg",
    categoryId: "cat-1",
    imageUrls: ["https://cdn.test/new.jpg"],
    cropYear: 2026,
    certifications: ["4C"],
  })
})

it("explains NOT_PRODUCT_OWNER, and a retry keeps the key until the images change (#913)", async () => {
  answer = () => errorBody(403, "NOT_PRODUCT_OWNER")
  renderDialog()
  const urls = screen.getByLabelText(/Đường dẫn ảnh/)
  await userEvent.type(urls, "https://cdn.test/new.jpg")
  await userEvent.click(save())

  expect((await screen.findByRole("alert")).textContent).toContain(
    "Sản phẩm không thuộc tổ chức của bạn"
  )
  await userEvent.click(save())
  await vi.waitFor(() => expect(puts).toHaveLength(2))
  expect(puts[1]?.key).toBe(puts[0]?.key)

  await screen.findByRole("alert")
  await userEvent.type(urls, "x")
  await userEvent.click(save())
  await vi.waitFor(() => expect(puts).toHaveLength(3))
  expect(puts[2]?.key).not.toBe(puts[0]?.key)
})
