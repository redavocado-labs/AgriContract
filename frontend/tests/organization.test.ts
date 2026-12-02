import { describe, expect, it, vi, beforeEach } from "vitest"
import { AxiosError, AxiosHeaders } from "axios"
const http = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("@/shared/api/client", () => ({
  apiClient: http,
  newIdempotencyKey: () => "test-idem-key",
}))
import {
  getOrganizationProfile,
  isMissingProfile,
  parseProfile,
  organizationFormSchema,
  registrationRequest,
  registerOrganization,
  organizationErrorMessage,
  registrationRoleProblem,
} from "../src/features/organization/api/profile"
import { canUseContractActions } from "../src/features/organization/hooks/use-organization-permissions"
import {
  selectOrganizationDocuments,
  uploadOrganizationDocument,
} from "../src/features/organization/api/documents"

const userId = "test-user"
const data = {
  userId,
  organizationName: "Doanh nghiệp kiểm thử",
  role: "BUYER",
  verificationStatus: "PENDING",
}
const values = {
  organizationName: "  Doanh nghiệp kiểm thử  ",
  role: "BUYER" as const,
  email: " lien-he@example.test ",
  phone: "",
  address: "  Địa chỉ thử  ",
}
const envelope = (status: number, code: string) => ({
  timestamp: "2026-11-22T03:00:00Z",
  status,
  error: "Error",
  code,
  message: "detail",
  path: "/api/v1/users/me",
  traceId: "trace",
})
function failure(status: number, body: unknown, url = "/api/v1/users/me") {
  const config = { url, method: "get", headers: new AxiosHeaders() }
  return new AxiosError("failed", "ERR_BAD_RESPONSE", config, undefined, {
    status,
    statusText: "",
    config,
    headers: {},
    data: body,
  })
}
beforeEach(() => vi.clearAllMocks())

describe("organization profile API", () => {
  it("accepts only the current actor's exact missing-profile response", async () => {
    const error = failure(404, envelope(404, "USER_NOT_FOUND"))
    expect(isMissingProfile(error)).toBe(true)
    http.get.mockRejectedValue(error)
    expect(await getOrganizationProfile(userId)).toBeNull()
  })
  it.each([
    failure(404, "Not Found"),
    failure(404, { success: false, error: "Not Found" }),
    failure(404, envelope(404, "NOT_FOUND")),
    failure(404, envelope(404, "USER_NOT_FOUND"), "/wrong-endpoint"),
    failure(403, envelope(403, "USER_NOT_FOUND")),
  ])("does not mistake an unknown failure for onboarding", async (error) => {
    http.get.mockRejectedValue(error)
    await expect(getOrganizationProfile(userId)).rejects.toBe(error)
  })
  it("safely handles optional fields without inventing verification", () => {
    const profile = parseProfile({ userId }, userId)
    expect(profile.organizationName).toBeNull()
    expect(profile.verificationStatus).toBeNull()
    expect(profile.phone).toBeNull()
    expect(() => parseProfile({ ...data, userId: "other" }, userId)).toThrow()
    expect(() => parseProfile(null, userId)).toThrow()
  })
  it("fetches /me through the shared client with cancellation", async () => {
    http.get.mockResolvedValue({ data })
    const signal = new AbortController().signal
    expect((await getOrganizationProfile(userId, signal))?.role).toBe("BUYER")
    expect(http.get).toHaveBeenCalledWith("/api/v1/users/me", { signal })
  })
  it("sends only the actual DTO fields and accepts the server's status", async () => {
    http.post.mockResolvedValue({
      data: {
        ...data,
        email: "lien-he@example.test",
        emailVerified: false,
        verificationEmailSent: true,
        verificationCodeExpiresAt: "2026-11-22T03:10:00Z",
      },
    })
    const result = await registerOrganization(values, userId, ["BUYER"])
    expect(http.post).toHaveBeenCalledWith(
      "/api/v1/users/register",
      {
        organizationName: "Doanh nghiệp kiểm thử",
        email: "lien-he@example.test",
        phone: null,
        address: "Địa chỉ thử",
      },
      { headers: { "Idempotency-Key": "test-idem-key" } }
    )
    expect(result.profile.verificationStatus).toBe("PENDING")
    expect(result.profile.emailVerified).toBe(false)
    expect(result.verificationEmailSent).toBe(true)
  })
  it("sends the form's email in the body and no X-User-Email header (#343)", async () => {
    http.post.mockResolvedValue({ data: { ...data, email: "lien-he@example.test" } })
    await registerOrganization(values, userId, ["BUYER"])
    const [, body, config] = http.post.mock.calls[0]
    expect(body.email).toBe("lien-he@example.test")
    // the email travels in RegisterUserRequest only; user-service no longer reads a header (#314)
    expect(config?.headers?.["X-User-Email"]).toBeUndefined()
    expect(config?.headers?.["Idempotency-Key"]).toBe("test-idem-key")
  })
  it("treats a retry for an existing profile as success, without claiming a new code was sent", async () => {
    // registerUser is idempotent: an existing profile comes back as stored, without the verification fields
    http.post.mockResolvedValue({
      data: { ...data, email: "lien-he@example.test", emailVerified: true },
    })
    const result = await registerOrganization(values, userId, ["BUYER"])
    expect(result.profile.userId).toBe(userId)
    expect(result.profile.emailVerified).toBe(true)
    expect(result.verificationEmailSent).toBeUndefined()
    expect(result.verificationCodeExpiresAt).toBeUndefined()
  })
  it.each([
    envelope(400, "VALIDATION_FAILED"),
    envelope(400, "SOME_OTHER_400"),
  ])("shows a 400 from registerUser as a validation error ($code)", async (body) => {
    const error = failure(400, body, "/api/v1/users/register")
    http.post.mockRejectedValue(error)
    await expect(registerOrganization(values, userId, ["BUYER"])).rejects.toBe(error)
    const message = organizationErrorMessage(error)
    expect(message).toMatch(/hợp lệ|kiểm tra/)
    expect(message).not.toContain("detail")
  })
  it("requires a well-formed contact email", () => {
    expect(
      organizationFormSchema.safeParse({ ...values, email: "" }).success
    ).toBe(false)
    expect(
      organizationFormSchema.safeParse({ ...values, email: "khong-hop-le" })
        .success
    ).toBe(false)
  })
  it("maps user-service ErrorEnvelope codes to Vietnamese messages", () => {
    expect(
      organizationErrorMessage(
        failure(409, envelope(409, "EMAIL_ALREADY_CLAIMED"))
      )
    ).toContain("đã được một tài khoản khác")
  })
  it("validates a nonblank organization name without inventing phone policy", () => {
    expect(
      organizationFormSchema.safeParse({ ...values, organizationName: "   " })
        .success
    ).toBe(false)
    expect(
      organizationFormSchema.safeParse({ ...values, phone: "+84 123 456" })
        .success
    ).toBe(true)
  })
  it("blocks role mismatch, no role, privileged-only and ambiguous roles before POST", async () => {
    for (const roles of [
      [],
      ["SELLER"],
      ["ADMIN"],
      ["BUYER", "SELLER"],
      ["BUYER", "ADMIN"],
    ] as const) {
      await expect(
        registerOrganization(values, userId, [...roles])
      ).rejects.toThrow()
    }
    expect(http.post).not.toHaveBeenCalled()
    expect(registrationRoleProblem(["SELLER"], "SELLER")).toBeNull()
    expect(
      registrationRequest({ ...values, role: "SELLER" }, ["SELLER"])
    ).not.toHaveProperty("role")
  })
  it.each([401, 403, 404, 500])(
    "preserves HTTP %i errors for UI/auth handling",
    async (status) => {
      const error = failure(status, { success: false, error: "unavailable" })
      http.get.mockRejectedValue(error)
      await expect(getOrganizationProfile(userId)).rejects.toBe(error)
      expect(organizationErrorMessage(error)).not.toContain("unavailable")
    }
  )
  it("preserves network failure and offers a localized message", async () => {
    http.get.mockRejectedValue(new AxiosError("network"))
    await expect(getOrganizationProfile(userId)).rejects.toThrow()
    expect(organizationErrorMessage(new AxiosError("network"))).toContain(
      "Không kết nối"
    )
  })
})

describe("verification permissions", () => {
  it.each(["PENDING", "REJECTED", "NEW_UNKNOWN_STATUS", null])(
    "never permits create/sign for %s",
    (verificationStatus) => {
      expect(
        canUseContractActions(
          parseProfile({ ...data, verificationStatus }, userId),
          ["BUYER"]
        )
      ).toBe(false)
    }
  )
  it("requires verified profile plus matching participant role", () => {
    const profile = parseProfile(
      { ...data, verificationStatus: "VERIFIED" },
      userId
    )
    expect(canUseContractActions(profile, ["BUYER"])).toBe(true)
    expect(canUseContractActions(profile, ["SELLER"])).toBe(false)
    expect(canUseContractActions(null, ["BUYER"])).toBe(false)
  })
})

it("document adapter never sends files or returns fake upload success", async () => {
  const file = { name: "local-document", size: 10 } as File
  const [document] = selectOrganizationDocuments([file])
  expect(document.storage).toBe("local-only")
  await expect(uploadOrganizationDocument(document)).rejects.toThrow(
    "chưa sẵn sàng"
  )
  expect(http.post).not.toHaveBeenCalled()
})
