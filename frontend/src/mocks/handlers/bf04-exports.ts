import { http, HttpResponse } from "msw"

const UTF8_BOM = "\uFEFF"

export const bf04ExportHandlers = [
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
]
