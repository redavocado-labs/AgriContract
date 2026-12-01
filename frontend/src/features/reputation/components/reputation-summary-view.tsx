import { useState } from "react"

import { login } from "@/shared/auth/keycloak"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { ReputationSummary } from "../api/public-summary"

const LOCK_STATUS = {
  ACTIVE: "Đang khoá",
  EXPIRED: "Đã hết hạn",
  UNLOCKED_EARLY: "Đã mở khoá sớm",
}

const date = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
})

export function ReputationDetails({
  summary,
}: {
  summary: ReputationSummary
}) {
  return (
    <div className="space-y-6">
      <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
        <h2 className="text-h2 font-bold text-text-primary">Điểm uy tín</h2>
        {summary.score === null ? (
          <p className="text-meta text-text-secondary">
            Chưa có dữ liệu uy tín
          </p>
        ) : (
          <p className="font-mono text-money-lg font-bold whitespace-nowrap tabular-nums text-text-primary">
            {`${summary.score} / 100`}
          </p>
        )}
        {summary.locked ? (
          <StatusBadge variant="danger">Đang bị khoá giao dịch</StatusBadge>
        ) : null}
      </section>

      <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
        <h2 className="text-h2 font-bold text-text-primary">
          Lịch sử khoá giao dịch
        </h2>
        {summary.lockHistory.length === 0 ? (
          <p className="text-meta text-text-secondary">
            Chưa ghi nhận lần khoá giao dịch nào.
          </p>
        ) : (
          <ul className="divide-y divide-border-soft">
            {summary.lockHistory.map((lock, index) => (
              <li
                key={`${lock.lockedAt}-${lock.penalizedRole}-${index}`}
                className="flex flex-wrap items-center justify-between gap-2 py-3 text-meta"
              >
                <div>
                  <div className="font-semibold text-text-primary">
                    {`${lock.penalizedRole === "BUYER" ? "Bên mua" : "Bên bán"} · ${lock.lockDurationDays} ngày`}
                  </div>
                  <div className="text-caption text-text-secondary whitespace-nowrap">
                    <time dateTime={lock.lockedAt}>
                      {date.format(new Date(lock.lockedAt))}
                    </time>
                    {" – "}
                    <time dateTime={lock.lockedUntil}>
                      {date.format(new Date(lock.lockedUntil))}
                    </time>
                  </div>
                </div>
                <StatusBadge
                  variant={lock.status === "ACTIVE" ? "danger" : "neutral"}
                >
                  {LOCK_STATUS[lock.status]}
                </StatusBadge>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export function ReputationSignIn() {
  const [error, setError] = useState(false)

  return (
    <div className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <p className="text-body text-text-primary">
        Đăng nhập để xem hồ sơ uy tín
      </p>
      <Button
        size="lg"
        onClick={() => {
          setError(false)
          void login().catch(() => setError(true))
        }}
      >
        <span>Đăng nhập</span>
      </Button>
      {error ? (
        <Banner role="alert" variant="danger">
          Không thể mở hệ thống đăng nhập. Vui lòng thử lại.
        </Banner>
      ) : null}
    </div>
  )
}
