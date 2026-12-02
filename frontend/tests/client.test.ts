import { beforeEach, describe, expect, it, vi } from "vitest"
import { AxiosError } from "axios"

const auth = vi.hoisted(() => ({
  keycloak: { authenticated: true },
  login: vi.fn(),
  refreshAccessToken: vi.fn(),
}))
vi.mock("../src/shared/auth/keycloak", () => auth)
vi.stubGlobal("window", { location: { origin: "http://localhost:5173" } })
vi.stubEnv("VITE_API_BASE_URL", "http://localhost:8080")
const { apiClient, newIdempotencyKey } =
  await import("../src/shared/api/client")

beforeEach(() => {
  vi.clearAllMocks()
  auth.keycloak.authenticated = true
  auth.refreshAccessToken.mockResolvedValue("fresh-token")
})

describe("Gateway authentication", () => {
  it("refreshes before sending and returns the raw DTO", async () => {
    const adapter = vi.fn(async (config) => {
      expect(auth.refreshAccessToken).toHaveBeenCalledOnce()
      expect(config.headers.get("Authorization")).toBe("Bearer fresh-token")
      return {
        config,
        status: 200,
        statusText: "OK",
        headers: {},
        data: { userId: "user" },
      }
    })
    const response = await apiClient.get("/api/v1/users/me", { adapter })
    expect(response.data).toEqual({ userId: "user" })
  })
  it("rejects cross-origin URLs and Gateway overrides before attaching tokens", async () => {
    const adapter = vi.fn()
    await expect(
      apiClient.get("https://external.test/", { adapter })
    ).rejects.toThrow()
    await expect(
      apiClient.get("/api/v1/users/me", {
        baseURL: "https://external.test",
        adapter,
      })
    ).rejects.toThrow()
    expect(auth.refreshAccessToken).not.toHaveBeenCalled()
    expect(adapter).not.toHaveBeenCalled()
  })
  it("does not dispatch an API request after refresh failure", async () => {
    const adapter = vi.fn()
    auth.refreshAccessToken.mockRejectedValue(new Error("expired"))
    await expect(
      apiClient.get("/api/v1/users/me", { adapter })
    ).rejects.toThrow("expired")
    expect(adapter).not.toHaveBeenCalled()
  })
  it("redirects unauthenticated users without dispatching", async () => {
    auth.keycloak.authenticated = false
    const adapter = vi.fn()
    await expect(
      apiClient.get("/api/v1/users/me", { adapter })
    ).rejects.toThrow()
    expect(auth.login).toHaveBeenCalledOnce()
    expect(adapter).not.toHaveBeenCalled()
  })
  it.each([401, 403])(
    "handles HTTP %i without replaying a write",
    async (status) => {
      const adapter = vi.fn(async (config) => {
        throw new AxiosError("failed", "ERR_BAD_RESPONSE", config, undefined, {
          config,
          status,
          statusText: "",
          headers: {},
          data: { status, code: "STEP_UP_REQUIRED", message: "" },
        })
      })
      await expect(
        apiClient.post("/api/v1/example", {}, { adapter })
      ).rejects.toThrow()
      expect(adapter).toHaveBeenCalledOnce()
      expect(auth.login).toHaveBeenCalledTimes(status === 401 ? 1 : 0)
    }
  )
  it("creates a different idempotency UUID per explicit invocation", () => {
    const first = newIdempotencyKey()
    expect(first).toMatch(/^[0-9a-f-]{36}$/)
    expect(newIdempotencyKey()).not.toBe(first)
  })
})

describe("server field-level error mapping", () => {
  it("parses Java VALIDATION_FAILED field pairs and maps them to Vietnamese form errors", async () => {
    const { applyServerFieldErrors, extractServerFieldErrors } = await import(
      "@/shared/api/errors"
    )
    const error = new AxiosError("bad", "ERR_BAD_REQUEST", undefined, undefined, {
      config: {} as never,
      status: 400,
      statusText: "Bad Request",
      headers: {},
      data: {
        timestamp: "2026-12-02T01:00:00Z",
        status: 400,
        error: "Bad Request",
        code: "VALIDATION_FAILED",
        message: "email: must be a well-formed email address, organizationName: must not be blank",
        path: "/api/v1/users/register",
        traceId: "trace-1",
      },
    })
    expect(extractServerFieldErrors(error)).toEqual([
      { field: "email", rawMessage: "must be a well-formed email address" },
      { field: "organizationName", rawMessage: "must not be blank" },
    ])
    const setError = vi.fn()
    const applied = applyServerFieldErrors(
      error,
      setError,
      ["email", "organizationName"] as const,
      { email: "Email không hợp lệ." }
    )
    expect(applied).toBe(true)
    expect(setError).toHaveBeenCalledWith("email", {
      type: "server",
      message: "Email không hợp lệ.",
    })
    expect(setError).toHaveBeenCalledWith("organizationName", {
      type: "server",
      message: "Giá trị chưa hợp lệ. Vui lòng kiểm tra lại.",
    })
  })

  it("maps nested terms.* server fields to flat react-hook-form inputs", async () => {
    const { applyServerFieldErrors } = await import("@/shared/api/errors")
    const error = new AxiosError("bad", "ERR_BAD_REQUEST", undefined, undefined, {
      config: {} as never,
      status: 400,
      statusText: "Bad Request",
      headers: {},
      data: {
        timestamp: "2026-12-02T01:00:00Z",
        status: 400,
        error: "Bad Request",
        code: "VALIDATION_FAILED",
        message: "terms.agreedPrice: must be within price bounds",
        path: "/api/v1/contracts",
        traceId: "trace-2",
      },
    })
    const setError = vi.fn()
    const applied = applyServerFieldErrors(error, setError, ["agreedPrice"], {
      agreedPrice: "Đơn giá nằm ngoài biên độ giá.",
    })
    expect(applied).toBe(true)
    expect(setError).toHaveBeenCalledWith("agreedPrice", {
      type: "server",
      message: "Đơn giá nằm ngoài biên độ giá.",
    })
  })
})
