import { useState } from "react"
import { Link } from "react-router-dom"

import { login } from "@/shared/auth/keycloak"
import { TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ReputationDonut } from "@/shared/ui/reputation-donut"
import { StatTile } from "@/shared/ui/stat-tile"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { ReputationSummary } from "../api/public-summary"

const LOCK_STATUS = {
  ACTIVE: { label: "Đang khoá", variant: "danger" as const },
  EXPIRED: { label: "Đã hết hạn", variant: "neutral" as const },
  UNLOCKED_EARLY: { label: "Đã mở khoá sớm", variant: "success" as const },
}

const date = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
})

function scoreTierLabel(score: number) {
  if (score >= 85) return "Uy tín cao"
  if (score >= 70) return "Uy tín tốt"
  return "Cần lưu ý"
}

export function ReputationDetails({
  summary,
}: {
  summary: ReputationSummary
}) {
  const activeLockCount = summary.lockHistory.filter(
    (lock) => lock.status === "ACTIVE"
  ).length

  return (
    <TwoColumn
      aside={
        <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
          <h2 className="text-h3 font-bold text-text-primary">
            Cơ chế uy tín trên AgriContract
          </h2>
          <ul className="space-y-3 text-meta text-text-secondary">
            <li className="flex items-start gap-2.5">
              <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                shield
              </span>
              <span>
                Cáo buộc từ một phía không bao giờ tự động trừ điểm hay khoá
                giao dịch của đối tác.
              </span>
            </li>
            <li className="flex items-start gap-2.5">
              <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                gavel
              </span>
              <span>
                Chỉ quyết định chế tài cuối cùng sau giám định độc lập và trọng
                tài mới tác động tới hồ sơ uy tín.
              </span>
            </li>
            <li className="flex items-start gap-2.5">
              <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                fact_check
              </span>
              <span>
                Mọi quyết định khoá hoặc mở khoá sớm đều được ghi nhận công khai
                theo thời hạn cụ thể.
              </span>
            </li>
          </ul>
          <div className="pt-1">
            <Link
              to="/listings"
              className={buttonVariants({
                variant: "outline",
                className: "w-full",
              })}
            >
              <span>Quay lại sàn nguồn hàng</span>
            </Link>
          </div>
        </section>
      }
    >
      <div className="space-y-6">
        <section className="space-y-5 rounded-lg border border-border bg-surface p-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-h2 font-bold text-text-primary">Điểm uy tín</h2>
            {summary.locked ? (
              <StatusBadge variant="danger">Đang bị khoá giao dịch</StatusBadge>
            ) : (
              <StatusBadge variant="success">Được phép giao dịch</StatusBadge>
            )}
          </div>

          {summary.score === null ? (
            <div className="rounded-md bg-surface-subtle p-4 space-y-1">
              <p className="text-body-sm font-semibold text-text-primary">
                Chưa có dữ liệu uy tín
              </p>
              <p className="text-meta text-text-secondary">
                Điểm uy tín (thang 100) sẽ được cập nhật khi đối tác phát sinh
                các đợt giao dịch đã tất toán trên hệ thống.
              </p>
            </div>
          ) : (
            <div className="flex flex-wrap items-center gap-5">
              <ReputationDonut
                score={summary.score}
                size={76}
                label={scoreTierLabel(summary.score)}
              />
              <div className="space-y-0.5">
                <p className="font-mono text-money-lg font-bold whitespace-nowrap tabular-nums text-text-primary">
                  {`${summary.score} / 100`}
                </p>
                <p className="text-caption text-text-secondary">
                  Tổng hợp từ lịch sử thực hiện hợp đồng và biên bản tất toán
                </p>
              </div>
            </div>
          )}

          <div className="grid grid-cols-2 gap-4">
            <StatTile
              label="Trạng thái giao dịch"
              value={summary.locked ? "Đang khoá" : "Bình thường"}
              tone={summary.locked ? "fail" : "ok"}
              note={
                summary.locked
                  ? `${activeLockCount} lệnh khoá đang hiệu lực`
                  : "Không có hạn chế hoạt động"
              }
            />
            <StatTile
              label="Lịch sử khoá"
              value={String(summary.lockHistory.length)}
              tone={summary.lockHistory.length > 0 ? "warn" : "ok"}
              note={
                summary.lockHistory.length > 0
                  ? "Tổng số lần từng bị khoá"
                  : "Chưa từng bị khoá giao dịch"
              }
            />
          </div>
        </section>

        <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
          <h2 className="text-h2 font-bold text-text-primary">
            Lịch sử khoá giao dịch
          </h2>
          {summary.lockHistory.length === 0 ? (
            <EmptyState
              icon="verified_user"
              title="Chưa ghi nhận lần khoá giao dịch nào."
              description="Đối tác chưa phát sinh quyết định khoá uy tín nào trên hệ thống."
            />
          ) : (
            <ul className="divide-y divide-border-soft">
              {summary.lockHistory.map((lock, index) => {
                const status = LOCK_STATUS[lock.status]
                return (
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
                    <StatusBadge variant={status.variant}>
                      {status.label}
                    </StatusBadge>
                  </li>
                )
              })}
            </ul>
          )}
        </section>
      </div>
    </TwoColumn>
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
