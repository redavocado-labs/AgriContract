import { useState } from "react"
import { ROLE_LABELS, type AppRole } from "@/shared/auth/auth-store"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton, SkeletonRow, SkeletonText } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { kycErrorMessage, type VerificationStatus } from "../api/kyc"
import { useKycProfile, useKycQueue } from "../hooks/use-kyc"
import { KycProfileDetail } from "./kyc-profile-detail"
import { kycStatusMeta } from "./kyc-status-meta"

const statusTabs: { key: VerificationStatus; label: string }[] = [
  { key: "PENDING", label: "Chờ duyệt" },
  { key: "VERIFIED", label: "Đã duyệt" },
  { key: "REJECTED", label: "Đã từ chối" },
]

export function KycReviewWorkbench() {
  const [status, setStatus] = useState<VerificationStatus>("PENDING")
  const [page, setPage] = useState(0)
  const [selectedId, setSelectedId] = useState<string | null>(null)

  const queue = useKycQueue(status, page)
  const items = queue.data?.content ?? []
  const activeId =
    selectedId && items.some((item) => item.userId === selectedId)
      ? selectedId
      : (items[0]?.userId ?? null)
  const profile = useKycProfile(activeId)

  function switchStatus(next: string) {
    const resolved = statusTabs.some((t) => t.key === next)
      ? (next as VerificationStatus)
      : "PENDING"
    setStatus(resolved)
    setPage(0)
    setSelectedId(null)
  }

  return (
    <div className="space-y-4">
      <Banner variant="info">
        Mỗi lần mở chi tiết hồ sơ sẽ được hệ thống ghi nhận nhật ký truy cập dữ liệu hạn chế.
      </Banner>

      <TabsUnderline
        tabs={statusTabs}
        value={status}
        onChange={switchStatus}
        scrollable
      />

      {queue.isPending ? (
        <div className="space-y-3 rounded-md border border-border bg-surface p-4">
          <Skeleton className="h-6 w-48" />
          <SkeletonRow className="h-16" />
          <SkeletonRow className="h-16" />
        </div>
      ) : queue.isError ? (
        <Banner
          variant="danger"
          actionLabel="Thử lại"
          onAction={() => void queue.refetch()}
        >
          {kycErrorMessage(queue.error)}
        </Banner>
      ) : items.length === 0 ? (
        <EmptyState
          title="Không có hồ sơ nào trong mục này"
          description="Danh sách hồ sơ theo trạng thái đã chọn hiện đang trống."
        />
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-[320px_minmax(0,1fr)]">
          <section
            aria-label="Hàng chờ hồ sơ KYC"
            className="flex flex-col overflow-hidden rounded-md border-[0.5px] border-border bg-surface"
          >
            {items.map((item, index) => {
              const isActive = item.userId === activeId
              const badge = kycStatusMeta[item.verificationStatus]
              const roleLabel =
                ROLE_LABELS[item.role as AppRole] ?? item.role ?? "Chưa rõ vai trò"
              return (
                <button
                  key={item.userId}
                  type="button"
                  onClick={() => setSelectedId(item.userId)}
                  className={cn(
                    "flex flex-col items-start gap-1.5 border-l-2 px-4 py-3 text-left",
                    index > 0 && "border-t-[0.5px] border-t-border",
                    isActive
                      ? "border-l-primary bg-primary-tint"
                      : "border-l-transparent hover:bg-surface-muted"
                  )}
                >
                  <div
                    className={cn(
                      "w-full truncate text-sm",
                      isActive ? "font-medium text-primary" : "text-text-primary"
                    )}
                  >
                    {item.organizationName || item.userId}
                  </div>
                  <div className="flex flex-wrap items-center gap-2 text-xs text-text-secondary">
                    <span>{roleLabel}</span>
                    <span className="font-mono text-micro">{item.userId.slice(0, 8)}</span>
                  </div>
                  <StatusBadge variant={badge.variant}>{badge.label}</StatusBadge>
                </button>
              )
            })}
            {queue.data && queue.data.totalPages > 1 && (
              <div className="border-t-[0.5px] border-border p-3">
                <Pagination
                  page={page + 1}
                  totalPages={queue.data.totalPages}
                  onPageChange={(next) => {
                    setPage(next - 1)
                    setSelectedId(null)
                  }}
                />
              </div>
            )}
          </section>

          <section
            aria-label="Chi tiết hồ sơ KYC"
            className="min-w-0 self-start rounded-md border-[0.5px] border-border bg-surface p-4 sm:p-5 md:sticky md:top-20 lg:top-6"
          >
            {profile.isPending ? (
              <div className="space-y-3">
                <Skeleton className="h-6 w-56" />
                <SkeletonText className="h-28" />
              </div>
            ) : profile.isError ? (
              <Banner
                variant="danger"
                actionLabel="Tải lại"
                onAction={() => void profile.refetch()}
              >
                {kycErrorMessage(profile.error)}
              </Banner>
            ) : profile.data ? (
              <KycProfileDetail
                key={profile.data.userId}
                profile={profile.data}
              />
            ) : null}
          </section>
        </div>
      )}
    </div>
  )
}
