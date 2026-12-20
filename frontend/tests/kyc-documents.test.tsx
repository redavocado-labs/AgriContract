// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { http, HttpResponse } from "msw"
import { setupServer } from "msw/node"
import {
  afterAll,
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest"

vi.hoisted(() => {
  vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
})

vi.mock("@/shared/auth/keycloak", () => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn().mockResolvedValue("test-token"),
}))

import type { AdminUserProfile } from "@/features/kyc/api/kyc"
import {
  kycDocumentErrorMessage,
  type KycDocument,
} from "@/features/kyc/api/kyc-documents"
import { KycDocumentsPanel } from "@/features/kyc/components/kyc-documents-panel"
import { KycProfileDetail } from "@/features/kyc/components/kyc-profile-detail"
import { OrganizationDocuments } from "@/features/organization/components/organization-documents"
import {
  kycDocumentHandlers,
  resetKycDocumentMocks,
} from "@/mocks/handlers/kyc-documents"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ToastProvider } from "@/shared/ui/toast"

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

const server = setupServer(...kycDocumentHandlers)

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" })
})

afterAll(() => {
  server.close()
  vi.unstubAllEnvs()
})

beforeEach(() => {
  resetKycDocumentMocks([])
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

function renderWithProviders(
  ui: React.ReactNode,
  role: "BUYER" | "SELLER" | "OPERATOR" = "SELLER"
) {
  useAuthStore.setState({
    authenticated: true,
    userId: "11111111-1111-4111-8111-111111111111",
    roles: [role],
    authTime: Math.floor(Date.now() / 1000),
    status: "ready",
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={client}>{ui}</QueryClientProvider>
    </ToastProvider>
  )
}

function makeDoc(overrides: Partial<KycDocument> = {}): KycDocument {
  return {
    documentId: "aaaaaaaa-1111-4111-8111-111111111101",
    type: "BUSINESS_LICENSE",
    contentType: "application/pdf",
    sizeBytes: 870_400,
    status: "READY",
    uploadedAt: "2026-12-19T08:30:00Z",
    ...overrides,
  }
}

function makeOperatorProfile(
  overrides: Partial<AdminUserProfile> = {}
): AdminUserProfile {
  return {
    userId: "22222222-2222-4222-8222-222222222222",
    organizationName: "HTX Cà phê Ea Tu",
    role: "SELLER",
    email: "htx@eatu.vn",
    phone: "0912345678",
    verificationStatus: "PENDING",
    authorizationExpiresAt: null,
    verifiedByActorId: null,
    verifiedAt: null,
    rejectionReason: null,
    ...overrides,
  }
}

function makeAxiosError(status: number, code?: string) {
  const config = {
    url: "/api/v1/users/me/kyc-documents",
    method: "post",
    headers: new AxiosHeaders(),
  }
  const body = code
    ? {
        timestamp: "2026-12-19T08:00:00Z",
        status,
        error: code,
        code,
        message: "raw server message",
        path: "/api/v1/users/me/kyc-documents",
        traceId: "trace-1",
      }
    : { message: "raw error" }

  return new AxiosError("failed", "ERR_BAD_RESPONSE", config, undefined, {
    status,
    statusText: "",
    config,
    headers: {},
    data: body,
  })
}

describe("KYC documents panel (BUYER/SELLER)", () => {
  it("uploads raw file with type, Content-Type and Idempotency-Key, reuses key on 503 retry, and rotates key on new file", async () => {
    const user = userEvent.setup()
    const captured: Array<{
      type: string | null
      contentType: string | null
      idempotencyKey: string | null
      bodyText: string
    }> = []

    let failFirst = true
    server.use(
      http.post("*/api/v1/users/me/kyc-documents", async ({ request }) => {
        const url = new URL(request.url)
        const contentType = request.headers.get("Content-Type")
        const idempotencyKey = request.headers.get("Idempotency-Key")
        const bodyText = await request.text()
        captured.push({
          type: url.searchParams.get("type"),
          contentType,
          idempotencyKey,
          bodyText,
        })
        if (failFirst) {
          failFirst = false
          return HttpResponse.json(
            {
              timestamp: "2026-12-19T08:00:00Z",
              status: 503,
              error: "FILE_SERVICE_UNAVAILABLE",
              code: "FILE_SERVICE_UNAVAILABLE",
              message: "Storage down",
              path: url.pathname,
              traceId: "trace-503",
            },
            { status: 503 }
          )
        }
        return HttpResponse.json(
          makeDoc({
            documentId: crypto.randomUUID(),
            status: "PROCESSING",
          }),
          { status: 202 }
        )
      })
    )

    renderWithProviders(<KycDocumentsPanel verificationStatus="PENDING" />)
    expect(
      await screen.findByText(
        "Chưa có giấy tờ nào. Tải giấy phép kinh doanh để bắt đầu."
      )
    ).toBeTruthy()

    const fileInput = screen.getByLabelText("Chọn tệp giấy tờ")
    const firstFile = new File(["pdf-bytes-1"], "gpkd-1.pdf", {
      type: "application/pdf",
    })
    fireEvent.change(fileInput, { target: { files: [firstFile] } })
    await user.click(screen.getByRole("button", { name: "Tải lên" }))

    expect(
      await screen.findByText(
        "Kho lưu tệp tạm thời không khả dụng. Vui lòng thử lại sau."
      )
    ).toBeTruthy()

    // Retry the exact same file after 503 -> must reuse Idempotency-Key.
    await user.click(screen.getByRole("button", { name: "Tải lên" }))
    await waitFor(() => expect(captured.length).toBe(2))

    expect(captured[0]).toMatchObject({
      type: "BUSINESS_LICENSE",
      contentType: "application/pdf",
      bodyText: "pdf-bytes-1",
    })
    expect(captured[0]?.idempotencyKey).toMatch(UUID_PATTERN)
    expect(captured[1]?.idempotencyKey).toBe(captured[0]?.idempotencyKey)

    // Pick a different file -> must generate a new Idempotency-Key.
    const secondFile = new File(["jpg-bytes-2"], "gpkd-2.jpg", {
      type: "image/jpeg",
    })
    fireEvent.change(fileInput, { target: { files: [secondFile] } })
    await user.click(screen.getByRole("button", { name: "Tải lên" }))

    await waitFor(() => expect(captured.length).toBe(3))
    expect(captured[2]).toMatchObject({
      type: "BUSINESS_LICENSE",
      contentType: "image/jpeg",
      bodyText: "jpg-bytes-2",
    })
    expect(captured[2]?.idempotencyKey).toMatch(UUID_PATTERN)
    expect(captured[2]?.idempotencyKey).not.toBe(captured[0]?.idempotencyKey)
  })

  it("refuses a 12 MB file and a .docx file on the client without sending any request", async () => {
    const user = userEvent.setup()
    const uploadSpy = vi.fn()
    server.use(
      http.post("*/api/v1/users/me/kyc-documents", () => {
        uploadSpy()
        return HttpResponse.json(makeDoc(), { status: 202 })
      })
    )

    renderWithProviders(<KycDocumentsPanel verificationStatus="PENDING" />)
    await screen.findByText(
      "Chưa có giấy tờ nào. Tải giấy phép kinh doanh để bắt đầu."
    )

    const fileInput = screen.getByLabelText("Chọn tệp giấy tờ")

    const hugeFile = new File(["x"], "huge.pdf", { type: "application/pdf" })
    Object.defineProperty(hugeFile, "size", { value: 12 * 1024 * 1024 })
    fireEvent.change(fileInput, { target: { files: [hugeFile] } })
    await user.click(screen.getByRole("button", { name: "Tải lên" }))
    expect(
      screen.getByText("Tệp lớn hơn 10 MB. Vui lòng chọn tệp nhỏ hơn.")
    ).toBeTruthy()

    const docxFile = new File(["word"], "ho-so.docx", {
      type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    })
    fireEvent.change(fileInput, { target: { files: [docxFile] } })
    await user.click(screen.getByRole("button", { name: "Tải lên" }))
    expect(
      screen.getByText("Chỉ nhận tệp PDF, JPG hoặc PNG.")
    ).toBeTruthy()

    expect(uploadSpy).not.toHaveBeenCalled()
  })

  it("renders Đang kiểm tra, Sẵn sàng and Bị từ chối statuses, shows Xem only on READY, and hides Xoá when VERIFIED", async () => {
    resetKycDocumentMocks([
      makeDoc({
        documentId: "doc-ready",
        type: "BUSINESS_LICENSE",
        status: "READY",
      }),
      makeDoc({
        documentId: "doc-processing",
        type: "AUTHORIZATION_LETTER",
        status: "PROCESSING",
      }),
      makeDoc({
        documentId: "doc-failed",
        type: "OTHER",
        status: "FAILED",
      }),
    ])

    const pendingView = renderWithProviders(
      <KycDocumentsPanel verificationStatus="PENDING" />
    )
    expect(await screen.findByText("Sẵn sàng")).toBeTruthy()
    expect(screen.getByText("Đang kiểm tra")).toBeTruthy()
    expect(screen.getByText("Bị từ chối")).toBeTruthy()
    expect(screen.getAllByRole("button", { name: "Xem" })).toHaveLength(1)
    expect(screen.getAllByRole("button", { name: "Xoá" })).toHaveLength(3)
    pendingView.unmount()

    renderWithProviders(<KycDocumentsPanel verificationStatus="VERIFIED" />)
    expect(await screen.findByText("Sẵn sàng")).toBeTruthy()
    expect(screen.getAllByRole("button", { name: "Xem" })).toHaveLength(1)
    expect(screen.queryByRole("button", { name: "Xoá" })).toBeNull()
  })

  it("hides the upload form and shows the limit caption when 10 documents exist", async () => {
    resetKycDocumentMocks(
      Array.from({ length: 10 }, (_, index) =>
        makeDoc({ documentId: `doc-${index}` })
      )
    )

    renderWithProviders(<KycDocumentsPanel verificationStatus="PENDING" />)
    expect(
      await screen.findByText("Đã đủ 10 giấy tờ. Xoá bớt để tải thêm.")
    ).toBeTruthy()
    expect(screen.queryByLabelText("Chọn tệp giấy tờ")).toBeNull()
  })

  it("enables Gửi lại hồ sơ with Idempotency-Key when REJECTED with READY business license, and disables it without one", async () => {
    const user = userEvent.setup()
    resetKycDocumentMocks([
      makeDoc({ type: "BUSINESS_LICENSE", status: "PROCESSING" }),
    ])

    const disabledView = renderWithProviders(
      <KycDocumentsPanel verificationStatus="REJECTED" />
    )
    const disabledButton = (await screen.findByRole("button", {
      name: "Gửi lại hồ sơ",
    })) as HTMLButtonElement
    expect(disabledButton.disabled).toBe(true)
    expect(
      screen.getByText(
        "Cần một giấy phép kinh doanh ở trạng thái Sẵn sàng trước khi gửi lại."
      )
    ).toBeTruthy()
    disabledView.unmount()

    resetKycDocumentMocks([
      makeDoc({ type: "BUSINESS_LICENSE", status: "READY" }),
    ])
    let capturedKey: string | null = null
    server.use(
      http.post("*/api/v1/users/me/kyc/resubmit", ({ request }) => {
        capturedKey = request.headers.get("Idempotency-Key")
        return new HttpResponse(null, { status: 204 })
      })
    )

    const onProfileChanged = vi.fn()
    renderWithProviders(
      <KycDocumentsPanel
        verificationStatus="REJECTED"
        onProfileChanged={onProfileChanged}
      />
    )
    const enabledButton = (await screen.findByRole("button", {
      name: "Gửi lại hồ sơ",
    })) as HTMLButtonElement
    await waitFor(() => expect(enabledButton.disabled).toBe(false))

    await user.click(enabledButton)
    await waitFor(() => {
      expect(capturedKey).toMatch(UUID_PATTERN)
      expect(onProfileChanged).toHaveBeenCalledTimes(1)
    })
  })
})

describe("kycDocumentErrorMessage table", () => {
  it.each([
    [
      409,
      "PROFILE_VERIFIED",
      "Hồ sơ đã được duyệt nên không thể thêm hoặc xoá giấy tờ.",
    ],
    [
      409,
      "KYC_DOCUMENT_LIMIT_REACHED",
      "Đã đủ 10 giấy tờ. Xoá bớt một giấy tờ trước khi tải thêm.",
    ],
    [
      409,
      "KYC_DOCUMENTS_MISSING",
      "Cần ít nhất một giấy phép kinh doanh đã kiểm tra xong (Sẵn sàng).",
    ],
    [
      409,
      "FILE_NOT_READY",
      "Tệp đang được kiểm tra virus. Vui lòng thử lại sau ít phút.",
    ],
    [
      409,
      "FILE_REJECTED",
      "Tệp không qua kiểm tra virus. Vui lòng xoá và tải tệp khác.",
    ],
    [
      409,
      "LEGAL_HOLD",
      "Giấy tờ đang bị phong toả theo yêu cầu pháp lý nên chưa thể xoá.",
    ],
    [
      413,
      "FILE_TOO_LARGE",
      "Tệp lớn hơn 10 MB. Vui lòng chọn tệp nhỏ hơn.",
    ],
    [
      503,
      "FILE_SERVICE_UNAVAILABLE",
      "Kho lưu tệp tạm thời không khả dụng. Vui lòng thử lại sau.",
    ],
    [
      400,
      "VALIDATION_FAILED",
      "Tệp hoặc loại giấy tờ chưa hợp lệ. Chỉ nhận PDF, JPG, PNG.",
    ],
    [
      400,
      "VALIDATION_ERROR",
      "Tệp hoặc loại giấy tờ chưa hợp lệ. Chỉ nhận PDF, JPG, PNG.",
    ],
    [403, undefined, "Tài khoản này không có quyền với giấy tờ KYC."],
    [404, undefined, "Không tìm thấy giấy tờ. Danh sách đã được tải lại."],
  ])("maps HTTP %i (%s) to its exact Vietnamese message", (status, code, expected) => {
    expect(kycDocumentErrorMessage(makeAxiosError(status, code))).toBe(expected)
  })
})

describe("OPERATOR KYC review panel", () => {
  it("disables Duyệt hồ sơ with warning until a READY BUSINESS_LICENSE exists and only downloads when Xem is clicked", async () => {
    const user = userEvent.setup()
    const downloadSpy = vi.fn()
    const openSpy = vi.spyOn(window, "open").mockReturnValue(null)
    const createObjectURLSpy = vi
      .spyOn(URL, "createObjectURL")
      .mockReturnValue("blob:kyc-preview")

    server.use(
      http.get(
        "*/api/v1/admin/users/:userId/kyc-documents/:documentId",
        ({ params }) => {
          downloadSpy(params.userId, params.documentId)
          return new HttpResponse("%PDF-1.4\n% mock kyc\n%%EOF", {
            status: 200,
            headers: { "Content-Type": "application/pdf" },
          })
        }
      )
    )

    resetKycDocumentMocks([])
    const blockedView = renderWithProviders(
      <KycProfileDetail profile={makeOperatorProfile()} />,
      "OPERATOR"
    )
    expect(
      await screen.findByText("Người dùng chưa tải giấy tờ nào.")
    ).toBeTruthy()
    expect(
      screen.getByText(
        "Chưa có giấy phép kinh doanh đã kiểm tra xong. Không thể duyệt hồ sơ."
      )
    ).toBeTruthy()
    expect(
      (screen.getByRole("button", { name: "Duyệt hồ sơ" }) as HTMLButtonElement)
        .disabled
    ).toBe(true)
    expect(downloadSpy).not.toHaveBeenCalled()
    blockedView.unmount()

    resetKycDocumentMocks([
      makeDoc({
        documentId: "ready-license-id",
        type: "BUSINESS_LICENSE",
        status: "READY",
      }),
    ])
    renderWithProviders(
      <KycProfileDetail profile={makeOperatorProfile()} />,
      "OPERATOR"
    )
    expect(await screen.findByText("Sẵn sàng")).toBeTruthy()
    const verifyButton = screen.getByRole("button", {
      name: "Duyệt hồ sơ",
    }) as HTMLButtonElement
    await waitFor(() => expect(verifyButton.disabled).toBe(false))
    expect(downloadSpy).not.toHaveBeenCalled()

    await user.click(screen.getByRole("button", { name: "Xem" }))
    await waitFor(() => {
      expect(downloadSpy).toHaveBeenCalledWith(
        "22222222-2222-4222-8222-222222222222",
        "ready-license-id"
      )
      expect(createObjectURLSpy).toHaveBeenCalledTimes(1)
      expect(openSpy).toHaveBeenCalledWith(
        "blob:kyc-preview",
        "_blank",
        "noopener"
      )
    })
  })
})

describe("OrganizationDocuments registration card", () => {
  it("renders only the registration guidance sentence and makes no API request", () => {
    const requestSpy = vi.fn()
    server.use(
      http.get("*/api/v1/users/me/kyc-documents", () => {
        requestSpy()
        return HttpResponse.json([])
      })
    )

    renderWithProviders(<OrganizationDocuments />)
    expect(screen.getByText("Giấy tờ doanh nghiệp")).toBeTruthy()
    expect(
      screen.getByText(
        "Sau khi đăng ký, tải giấy phép kinh doanh ở trang Hồ sơ doanh nghiệp để được duyệt."
      )
    ).toBeTruthy()
    expect(screen.queryByLabelText("Chọn tệp giấy tờ")).toBeNull()
    expect(requestSpy).not.toHaveBeenCalled()
  })
})
