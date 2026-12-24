import { http, HttpResponse } from "msw"

export const sellerInventoryHandlers = [
  http.post("*/api/v1/listings/:listingId/close", () =>
    new HttpResponse(null, { status: 204 })
  ),
  http.post("*/api/v1/listings/:listingId/reopen", () =>
    new HttpResponse(null, { status: 204 })
  ),
  http.get("*/api/v1/categories/mine", () =>
    HttpResponse.json([
      {
        categoryId: "cat-prop-1",
        name: "Cà phê Arabica Cầu Đất sơ chế mật ong",
        status: "PENDING",
        rejectionReason: null,
        proposedBy: "00000000-0000-4000-8000-000000000002",
        commodity: null,
      },
      {
        categoryId: "cat-prop-2",
        name: "Cà phê nhân Robusta chế biến ướt",
        status: "APPROVED",
        rejectionReason: null,
        proposedBy: "00000000-0000-4000-8000-000000000002",
        commodity: "COFFEE",
      },
      {
        categoryId: "cat-prop-3",
        name: "Hạt tiêu đen Đắk Nông",
        status: "REJECTED",
        rejectionReason: "Giai đoạn hiện tại chỉ hỗ trợ mặt hàng cà phê.",
        proposedBy: "00000000-0000-4000-8000-000000000002",
        commodity: null,
      },
    ])
  ),
  http.get("*/api/v1/plots/:registryEntryId/files", () =>
    HttpResponse.json([
      {
        fileId: "file-1111-4111-8111-111111111111",
        kind: "CADASTRAL_EXTRACT",
        contentType: "application/pdf",
        status: "READY",
        uploadedAt: "2026-12-20T04:00:00Z",
      },
      {
        fileId: "file-2222-4222-8222-222222222222",
        kind: "FIELD_PHOTO",
        contentType: "image/jpeg",
        status: "PROCESSING",
        uploadedAt: "2026-12-23T08:30:00Z",
      },
    ])
  ),
  http.get("*/api/v1/plots/:registryEntryId/files/:fileId", ({ params }) => {
    if (params.fileId === "file-2222-4222-8222-222222222222") {
      return HttpResponse.json(
        {
          code: "FILE_NOT_READY",
          message: "File scanning",
          status: 409,
        },
        { status: 409 }
      )
    }
    return new HttpResponse(new Uint8Array([37, 80, 68, 70]), {
      status: 200,
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": 'attachment; filename="trich-luc.pdf"',
      },
    })
  }),
  http.post("*/api/v1/plots/import-preview", () =>
    HttpResponse.json({
      plots: [
        {
          placemark: "Hộ Y Blưk Niê — Cư M’gar",
          ok: true,
          reason: null,
          geoJson: {
            type: "Polygon",
            coordinates: [
              [
                [108.07, 12.82],
                [108.08, 12.82],
                [108.08, 12.83],
                [108.07, 12.83],
                [108.07, 12.82],
              ],
            ],
          },
          areaHectares: 2.4,
        },
      ],
    })
  ),
]
