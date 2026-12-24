import assert from "node:assert/strict"
import { AxeBuilder } from "@axe-core/playwright"
import { expect, type Page, type TestInfo } from "@playwright/test"

import { buyerId, json, sellerId, test } from "./browser-fixture"

const VIEWPORTS = [
  { name: "mobile-390", width: 390, height: 844, runAxe: true },
  { name: "tablet-768", width: 768, height: 1024, runAxe: false },
  { name: "halfscreen-900", width: 900, height: 900, runAxe: false },
  { name: "desktop-1440", width: 1440, height: 900, runAxe: true },
] as const

async function expectNoHorizontalOverflow(
  page: Page,
  route: string,
  width: number
) {
  const metrics = await page.evaluate(async () => {
    await document.fonts.ready
    return {
      clientWidth: document.documentElement.clientWidth,
      scrollWidth: document.documentElement.scrollWidth,
    }
  })
  expect(
    metrics.scrollWidth,
    `Horizontal overflow on ${route} at ${width}px (scrollWidth=${metrics.scrollWidth} > clientWidth=${metrics.clientWidth})`
  ).toBeLessThanOrEqual(metrics.clientWidth)
}

async function expectNoSeriousAxeViolations(
  page: Page,
  info: TestInfo,
  label: string
) {
  const result = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"])
    .analyze()
  const serious = result.violations
    .filter(({ impact }) => impact === "serious" || impact === "critical")
    .map(({ id, impact, nodes }) => ({
      id,
      impact,
      targets: nodes.map(({ target, failureSummary }) => ({
        target,
        failureSummary,
      })),
    }))
  if (serious.length > 0) {
    await info.attach(`axe-${label}`, {
      body: JSON.stringify(serious, null, 2),
      contentType: "application/json",
    })
  }
  assert.deepEqual(serious, [], `Serious/critical axe violations on ${label}`)
}

function commonResponsiveApiHandler(
  request: { method: () => string; url: () => string },
  path: string
) {
  if (request.method() !== "GET") return undefined
  if (path === "/api/v1/users/me") {
    return json(200, {
      userId: buyerId,
      role: "BUYER",
      email: "buyer@xuatkhautaynguyen.vn",
      emailVerified: true,
      organizationName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      verificationStatus: "VERIFIED",
    })
  }
  if (path === "/api/v1/users/me/kyc-documents") {
    return json(200, [
      {
        documentId: "aaaaaaaa-1111-4111-8111-111111111101",
        type: "BUSINESS_LICENSE",
        contentType: "application/pdf",
        sizeBytes: 870400,
        status: "READY",
        uploadedAt: "2026-12-01T08:30:00Z",
        fileName: "giay-phep-kinh-doanh.pdf",
      },
    ])
  }
  if (path === "/api/v1/reference/provinces") {
    return json(200, [
      { code: "DAK_LAK", name: "Đắk Lắk" },
      { code: "LAM_DONG", name: "Lâm Đồng" },
    ])
  }
  if (path === "/api/v1/listings/saved") {
    return json(200, {
      content: [],
      page: 0,
      totalElements: 0,
      totalPages: 0,
      reputationStatus: "AVAILABLE",
    })
  }
  if (path === "/api/v1/listings") {
    return json(200, {
      content: [
        {
          listingId: "00000000-0000-4000-8000-000000000101",
          sellerId,
          productId: "00000000-0000-4000-8000-000000000102",
          productName: "Cà phê Robusta nhân xô sàng 16 Đắk Lắk",
          regionText: "Buôn Ma Thuột, Đắk Lắk",
          askingUnitPrice: "118900.00",
          unitOfMeasure: "KG",
          quantityAvailable: 12000,
          minOrderQuantity: 1000,
          status: "AVAILABLE",
          sellerName: "HTX Cà phê Ea Tu",
          sellerReputationScore: 94,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })
  }
  if (/^\/api\/v1\/prices\/COFFEE\/[^/]+\/items$/.test(path)) {
    const province = path.split("/")[5]
    return json(200, {
      commodity: "COFFEE",
      province,
      items: [{ itemSlug: "ca-phe-nhan-xo", itemName: "Cà phê nhân xô" }],
    })
  }
  if (/^\/api\/v1\/prices\/COFFEE\/[^/]+$/.test(path)) {
    const provinceSlug = path.split("/")[5] ?? "dak-lak"
    return json(200, {
      commodity: "COFFEE",
      itemSlug: "ca-phe-nhan-xo",
      itemName: "Cà phê nhân xô",
      province: "Đắk Lắk",
      provinceSlug,
      price: "118900.00",
      capturedAt: "2026-12-01",
      ingestedAt: "2026-12-01T07:00:00Z",
      source: "VNSAT_SCRAPE",
      stale: false,
      referenceSource: null,
    })
  }
  if (path === "/api/v1/consents/statements/TERMS_OF_USE") {
    return json(200, {
      code: "TERMS_OF_USE",
      version: "2026-12-v1",
      title: "Điều khoản sử dụng nền tảng AgriContract",
      text: "Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng nền tảng AgriContract.",
      statementHash:
        "a7f4e9c3b1d2f8e6a04c5e7d9b3a1f2e4c6d8a0b2e4f6a8c0d2e4f6a8b0c2d4e",
      effectiveAt: "2026-12-01T00:00:00Z",
    })
  }
  if (path === "/api/v1/consents") {
    return json(200, [
      {
        code: "TERMS_OF_USE",
        scopeType: "PLATFORM",
        scopeId: "platform",
        granted: true,
        statementVersion: "2026-12-v1",
        updatedAt: "2026-12-01T08:00:00Z",
      },
    ])
  }
  if (path === "/api/v1/consents/history") {
    return json(200, [])
  }
  if (path === "/api/v1/notifications/mine") {
    return json(200, {
      unreadCount: 1,
      content: [
        {
          notificationId: "00000000-0000-4000-8000-000000000301",
          type: "CONTRACT_OFFER_RECEIVED",
          contractId: "00000000-0000-4000-8000-000000000001",
          milestoneId: null,
          createdAt: "2026-12-01T09:00:00Z",
          readAt: null,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })
  }
  if (path === "/api/v1/notifications/preferences") {
    return json(200, {
      email: {
        contract: true,
        delivery: true,
        dispute: true,
        money: true,
      },
    })
  }
  if (path === "/api/v1/contracts") {
    return json(200, {
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
  }
  if (path === "/api/v1/rfqs") {
    return json(200, {
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
  }
  if (path === "/api/v1/conversations") {
    return json(200, {
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
  }
  if (path === "/api/v1/organizations/me") {
    return json(200, {
      organizationId: "00000000-0000-4000-8000-000000000401",
      taxCode: "6001234567",
      legalName: "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên",
      address: "Buôn Ma Thuột, Đắk Lắk",
      verificationStatus: "VERIFIED",
      myPermissions: ["TRADE", "ADMINISTER", "SIGN"],
      isLegalRepresentative: true,
      taxVerification: null,
    })
  }
  return undefined
}

const PUBLIC_ROUTES = [
  "/",
  "/how-it-works",
  "/escrow",
  "/prices",
  "/listings",
  "/terms",
]

const APP_ROUTES = [
  "/workspace",
  "/contracts",
  "/notifications",
  "/account",
  "/workspace/rfq",
  "/workspace/messages",
]

test("M-09 public routes (signed-in buyer with long org name & unread badge) have no overflow at 390/768/900/1440 and pass axe", async ({
  scenario,
  load,
}, info) => {
  test.setTimeout(90_000)
  const page = await scenario(commonResponsiveApiHandler, { actor: "BUYER" })
  await page.emulateMedia({ reducedMotion: "reduce" })
  for (const route of PUBLIC_ROUTES) {
    await load(page, route)
    await expect(page.getByRole("heading", { level: 1 }).first()).toBeVisible()
    for (const vp of VIEWPORTS) {
      await page.setViewportSize({ width: vp.width, height: vp.height })
      await expectNoHorizontalOverflow(page, route, vp.width)
      if (vp.runAxe) {
        await expectNoSeriousAxeViolations(page, info, `${route}-${vp.name}`)
      }
    }
  }
})

test("M-09 authenticated workspace routes have no overflow at 390/768/900/1440 and pass axe", async ({
  scenario,
  load,
}, info) => {
  test.setTimeout(90_000)
  const page = await scenario(commonResponsiveApiHandler, { actor: "BUYER" })
  await page.emulateMedia({ reducedMotion: "reduce" })
  for (const route of APP_ROUTES) {
    await load(page, route)
    await expect(page.getByRole("heading", { level: 1 }).first()).toBeVisible()
    for (const vp of VIEWPORTS) {
      await page.setViewportSize({ width: vp.width, height: vp.height })
      await expectNoHorizontalOverflow(page, route, vp.width)
      if (vp.runAxe) {
        await expectNoSeriousAxeViolations(page, info, `${route}-${vp.name}`)
      }
    }
  }
})
