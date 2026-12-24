import { http, HttpResponse } from "msw"

export const securityHandlers = [
  http.get("*/api/v1/admin/security/locks", () =>
    HttpResponse.json({
      locked: false,
      since: null,
      history: [
        {
          action: "UNLOCKED",
          reason:
            "Đã hoàn tất đối chiếu sổ cái ngân hàng và xác nhận toàn vẹn chữ ký.",
          verifierOrgId: "VN-VERIFIER-INDEP-01",
          occurredAt: "2026-12-20T09:30:00Z",
        },
        {
          action: "LOCKED",
          reason:
            "Phát hiện chênh lệch tạm thời trong đợt đối chiếu giao dịch cuối ngày.",
          verifierOrgId: "VN-VERIFIER-INDEP-01",
          occurredAt: "2026-12-20T07:15:00Z",
        },
      ],
    })
  ),
]
