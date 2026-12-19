import { http, HttpResponse } from "msw"
import { consentHandlers } from "./consents"
import { kycDocumentHandlers } from "./kyc-documents"
import { conversationHandlers } from "./conversations"
import { eudrHandlers } from "./eudr"
import { exportHandlers } from "./exports"
import { notificationHandlers } from "./notifications"
import { organizationHandlers } from "./organizations"
import { rfqHandlers } from "./rfq"

/**
 * MSW handlers for APIs marked `x-implementation: planned` or not yet shipped
 * by the backend. Active in DEV when `VITE_MOCK_API=planned` (alongside real
 * backend + Keycloak) or `VITE_MOCK_API=bf04` (full mock mode).
 *
 * Every handler MUST carry a `TODO(api): <capability>` tag so it can be
 * deleted as soon as the owning backend service ships the endpoint.
 */

// TODO(api): user-registration-analytics
// Planned endpoint: GET /api/v1/analytics/user-growth?year=YYYY
const PLANNED_USER_GROWTH = [
  { month: "07", buyers: 14, sellers: 22, verifiedKyc: 31 },
  { month: "08", buyers: 19, sellers: 28, verifiedKyc: 40 },
  { month: "09", buyers: 24, sellers: 35, verifiedKyc: 51 },
  { month: "10", buyers: 31, sellers: 42, verifiedKyc: 64 },
  { month: "11", buyers: 38, sellers: 49, verifiedKyc: 76 },
  { month: "12", buyers: 46, sellers: 58, verifiedKyc: 92 },
]

export const plannedHandlers = [
  // TODO(api): user-registration-analytics
  http.get("*/api/v1/analytics/user-growth", ({ request }) => {
    const url = new URL(request.url)
    const yearParam = Number(url.searchParams.get("year"))
    const year =
      Number.isInteger(yearParam) && yearParam >= 2000 && yearParam <= 2100
        ? yearParam
        : new Date().getFullYear()

    return HttpResponse.json({
      year,
      byMonth: PLANNED_USER_GROWTH.map((item) => ({
        ...item,
        month: `${item.month}/${year}`,
      })),
    })
  }),
  ...rfqHandlers,
  ...conversationHandlers,
  ...organizationHandlers,
  ...eudrHandlers,
  ...consentHandlers,
  ...kycDocumentHandlers,
  ...exportHandlers,
  ...notificationHandlers,
]
