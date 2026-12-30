// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import { afterAll, afterEach, beforeAll, beforeEach, expect, it, vi } from "vitest"

import { isShowableProductImage } from "@/features/listings/presentation"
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
const uploads: { key: string | null; type: string | null }[] = []
let uploadStatus = "PROCESSING"

const server = setupServer(
  http.post("*/api/v1/product-images", ({ request }) => {
    uploads.push({
      key: request.headers.get("Idempotency-Key"),
      type: request.headers.get("Content-Type"),
    })
    return HttpResponse.json(
      {
        imageId: "3f9a1c2e-7b4d-4e8f-9a0b-1c2d3e4f5a6b",
        imageUrl: NEW_URL,
        status: uploadStatus,
      },
      { status: 202 }
    )
  }),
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
  uploads.length = 0
  uploadStatus = "PROCESSING"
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

const NEW_URL =
  "http://localhost:8080/api/v1/product-images/3f9a1c2e-7b4d-4e8f-9a0b-1c2d3e4f5a6b"

const png = (name = "new.png", type = "image/png", size = 9) => {
  const file = new File(["x"], name, { type })
  Object.defineProperty(file, "size", { value: size })
  return file
}

const field = () =>
  screen.findByLabelText<HTMLInputElement>("Tải lên ảnh sản phẩm")

it("uploads a file, keeps the current image and saves through updateProduct (#839, #913)", async () => {
  const onOpenChange = renderDialog()
  await screen.findByText("Ảnh hiện tại 1")
  await userEvent.upload(await field(), png())
  await screen.findByText("new.png")
  await userEvent.click(save())

  await vi.waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false))
  expect(uploads).toHaveLength(1)
  expect(uploads[0]?.type).toBe("image/png")
  expect(uploads[0]?.key).toBeTruthy()
  expect(puts).toHaveLength(1)
  expect(puts[0]?.key).toBeTruthy()
  expect(puts[0]?.body).toEqual({
    name: "Robusta S18",
    unit: "kg",
    categoryId: "cat-1",
    imageUrls: ["https://cdn.test/old.jpg", NEW_URL],
    cropYear: 2026,
    certifications: ["4C"],
  })
})

it("refuses a wrong type or an image over 5 MB before sending it (#839)", async () => {
  renderDialog()
  await screen.findByText("Ảnh hiện tại 1")
  const user = userEvent.setup({ applyAccept: false })
  await user.upload(await field(), png("a.pdf", "application/pdf"))
  expect((await screen.findByRole("alert")).textContent).toContain("JPG hoặc PNG")
  await user.upload(await field(), png("big.png", "image/png", 5 * 1024 * 1024 + 1))
  await vi.waitFor(() =>
    expect(screen.getByRole("alert").textContent).toContain("5 MB")
  )
  expect(uploads).toHaveLength(0)
})

it("does not add an image whose scan already failed (#839)", async () => {
  uploadStatus = "FAILED"
  renderDialog()
  await screen.findByText("Ảnh hiện tại 1")
  await userEvent.upload(await field(), png())

  expect((await screen.findByRole("alert")).textContent).toContain("kiểm tra an toàn")
  expect(screen.queryByRole("button", { name: "Bỏ new.png" })).toBeNull()
})

it("needs at least one image, and explains a refused one (#839)", async () => {
  renderDialog()
  await userEvent.click(await screen.findByRole("button", { name: "Bỏ Ảnh hiện tại 1" }))
  await userEvent.click(save())
  expect((await screen.findByRole("alert")).textContent).toContain("ít nhất 1 ảnh")
  expect(puts).toHaveLength(0)

  answer = () => errorBody(400, "VALIDATION_FAILED")
  await userEvent.upload(await field(), png())
  await screen.findByText("new.png")
  await userEvent.click(save())
  await vi.waitFor(() =>
    expect(screen.getByRole("alert").textContent).toContain("Có ảnh không hợp lệ")
  )
})

it("explains NOT_PRODUCT_OWNER, and a retry keeps the key until the images change (#913)", async () => {
  answer = () => errorBody(403, "NOT_PRODUCT_OWNER")
  renderDialog()
  await screen.findByText("Ảnh hiện tại 1")
  await userEvent.click(save())

  expect((await screen.findByRole("alert")).textContent).toContain(
    "Sản phẩm không thuộc tổ chức của bạn"
  )
  await userEvent.click(save())
  await vi.waitFor(() => expect(puts).toHaveLength(2))
  expect(puts[1]?.key).toBe(puts[0]?.key)

  await screen.findByRole("alert")
  await userEvent.upload(await field(), png())
  await screen.findByText("new.png")
  await userEvent.click(save())
  await vi.waitFor(() => expect(puts).toHaveLength(3))
  expect(puts[2]?.key).not.toBe(puts[0]?.key)
})

it("shows https images and our gateway's uploads only (#839)", () => {
  expect(isShowableProductImage("https://cdn.test/a.jpg")).toBe(true)
  expect(isShowableProductImage(NEW_URL)).toBe(true)
  expect(isShowableProductImage("http://evil.test/api/v1/product-images/a")).toBe(false)
  expect(isShowableProductImage("data:image/png;base64,AA")).toBe(false)
})
