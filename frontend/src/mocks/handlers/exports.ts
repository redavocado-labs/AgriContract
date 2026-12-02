import { http, HttpResponse } from "msw"

// TODO(api): wave6-exports
// Planned endpoints:
// - GET /api/v1/contracts/export
// - GET /api/v1/contracts/purchase-listings
// - GET /api/v1/admin/audit/export
// - GET /api/v1/reputation/me/credit-export

const UTF8_BOM = "\uFEFF"

export const exportHandlers = [
  // TODO(api): export-my-contracts
  http.get("*/api/v1/contracts/export", () => {
    const csv =
      UTF8_BOM +
      [
        "MaHopDong,TrangThai,SanPham,KhoiLuongKg,TongGiaTriVND",
        "c-demo-001,ACTIVE,Cà phê Robusta nhân xô Đắk Lắk,5000,475000000.00",
        "c-demo-002,SETTLED,Cà phê Arabica Cầu Đất,2000,260000000.00",
      ].join("\n")

    return new HttpResponse(csv, {
      status: 200,
      headers: {
        "Content-Type": "text/csv; charset=utf-8",
        "Content-Disposition": 'attachment; filename="hop-dong-agricontract.csv"',
      },
    })
  }),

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

  // TODO(api): export-audit-records
  http.get("*/api/v1/admin/audit/export", () => {
    const csv =
      UTF8_BOM +
      [
        "GlobalSeq,SubjectType,SourceEventType,RecordHash,CreatedAt",
        "1,CONTRACT,contract.signed,aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa,2026-11-28T03:00:00Z",
        "2,CONTRACT,escrow.deposit_locked,bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb,2026-11-28T03:05:00Z",
      ].join("\n")

    return new HttpResponse(csv, {
      status: 200,
      headers: {
        "Content-Type": "text/csv; charset=utf-8",
        "Content-Disposition": 'attachment; filename="nhat-ky-bang-chung.csv"',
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
