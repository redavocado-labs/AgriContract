import { http, HttpResponse } from "msw"

// TODO(api): wave6-exports
// Remaining planned endpoints (contracts/export and admin/audit/export are live):
// - GET /api/v1/contracts/purchase-listings
// - GET /api/v1/reputation/me/credit-export

export const exportHandlers = [
  // TODO(api): purchase-listing-02-tndn
  http.get("*/api/v1/contracts/purchase-listings", ({ request }) => {
    const url = new URL(request.url)
    const from = url.searchParams.get("from") ?? "2026-11-01"
    const to = url.searchParams.get("to") ?? "2026-11-30"
    const format = url.searchParams.get("format") === "XLSX" ? "XLSX" : "PDF"

    if (format === "PDF") {
      return new HttpResponse("%PDF-1.4\n% Mock Bang ke 02/TNDN\n%%EOF", {
        status: 200,
        headers: {
          "Content-Type": "application/pdf",
          "Content-Disposition": `attachment; filename="bang-ke-02-tndn-${from}_${to}.pdf"`,
        },
      })
    }

    return new HttpResponse("PK\x03\x04MockXLSX02TNDN", {
      status: 200,
      headers: {
        "Content-Type":
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "Content-Disposition": `attachment; filename="bang-ke-02-tndn-${from}_${to}.xlsx"`,
      },
    })
  }),

  // TODO(api): seller-credit-export
  http.get("*/api/v1/reputation/me/credit-export", () => {
    return HttpResponse.json({
      organizationId: "22222222-2222-4222-8222-222222222222",
      organizationName: "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu",
      generatedAt: new Date().toISOString(),
      paymentHistory: {
        settledMilestones: 14,
        onTimeMilestones: 13,
      },
      tradingVolume: {
        settledContracts: 6,
        settledQuantityKg: 42500,
        settledAmount: "4037500000.00",
      },
      breaches: {
        attributedBreaches: 0,
        locks: 0,
      },
      tenure: {
        firstContractDate: "2025-11-15",
        activeMonthsSpan: 13,
      },
      distinctCounterparties: 4,
      disclaimer:
        "Reputation attestation from AgriContract trading records; not a credit score.",
    })
  }),
]
