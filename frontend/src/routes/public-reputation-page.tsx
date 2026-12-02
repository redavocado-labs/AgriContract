import { useQuery } from "@tanstack/react-query"
import { useParams } from "react-router-dom"
import { z } from "zod"

import {
  getPublicPartner,
  getPublicReputationSummary,
} from "@/features/reputation/api/public-summary"
import {
  ReputationDetails,
  ReputationSignIn,
} from "@/features/reputation/components/reputation-summary-view"
import { parseApiError } from "@/shared/api/errors"
import { ROLE_LABELS, useAuthStore } from "@/shared/auth/auth-store"
import { PublicShell } from "@/shared/layout"
import { Avatar } from "@/shared/ui/avatar"
import { EmptyState } from "@/shared/ui/empty-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

export function PublicReputationPage() {
  const { userId = "" } = useParams()
  const viewerId = useAuthStore((state) =>
    state.authenticated ? state.userId : undefined
  )
  const authStatus = useAuthStore((state) => state.status)
  const validId = z.guid().safeParse(userId).success
  const enabled = validId && authStatus === "ready" && Boolean(viewerId)

  const query = useQuery({
    queryKey: ["public-reputation", viewerId, userId],
    queryFn: ({ signal }) => getPublicReputationSummary(userId, signal),
    enabled,
    retry: false,
  })
  const partner = useQuery({
    queryKey: ["public-partner", viewerId, userId],
    queryFn: ({ signal }) => getPublicPartner(userId, signal),
    enabled,
    retry: false,
  })

  const status = query.isError ? parseApiError(query.error).status : undefined
  const unauthorized = status === 401 || status === 403

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Hồ sơ uy tín — AgriContract</title>

      <PageHeader
        crumbs={[
          { label: "Sàn nguồn hàng", to: "/listings" },
          { label: "Hồ sơ uy tín" },
        ]}
        title="Hồ sơ uy tín"
      />

      {!validId ? (
        <p role="status" className="text-body text-text-secondary">
          Đường dẫn hồ sơ uy tín không hợp lệ.
        </p>
      ) : null}

      {validId && authStatus === "error" ? (
        <p role="alert" className="text-body text-danger">
          Chưa kết nối được hệ thống đăng nhập.
        </p>
      ) : null}

      {validId && authStatus === "initializing" ? (
        <p role="status" className="text-body text-text-secondary">
          Đang kiểm tra phiên đăng nhập…
        </p>
      ) : null}

      {validId && authStatus === "ready" && !viewerId ? (
        <ReputationSignIn />
      ) : null}

      {enabled && query.isPending ? (
        <div role="status" aria-label="Đang tải hồ sơ uy tín" className="space-y-4">
          <Skeleton className="h-32" />
          <Skeleton className="h-44" />
        </div>
      ) : null}

      {enabled && query.isError ? (
        <EmptyState
          role="alert"
          variant="error"
          title={
            unauthorized
              ? "Không có quyền xem hồ sơ uy tín"
              : "Chưa tải được hồ sơ uy tín"
          }
          description={
            unauthorized
              ? "Vui lòng kiểm tra phiên đăng nhập."
              : "Vui lòng thử lại để tải hồ sơ."
          }
          {...(!unauthorized
            ? { actionLabel: "Thử lại", onAction: () => void query.refetch() }
            : {})}
        />
      ) : null}

      {enabled && query.isSuccess ? (
        <div className="space-y-6">
          {partner.isSuccess ? (
            <section className="flex flex-wrap items-center justify-between gap-4 rounded-lg border border-border bg-surface p-5">
              <div className="flex items-center gap-3.5">
                <Avatar name={partner.data.organizationName} size={48} />
                <div className="space-y-1">
                  <h2 className="text-h2 font-bold text-text-primary">
                    {partner.data.organizationName}
                  </h2>
                  <p className="text-meta text-text-secondary">
                    {`${ROLE_LABELS[partner.data.role]}${
                      partner.data.verificationStatus === "VERIFIED"
                        ? " · Hồ sơ đã xác minh"
                        : ""
                    }`}
                  </p>
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge variant="neutral">
                  {ROLE_LABELS[partner.data.role]}
                </StatusBadge>
                {partner.data.verificationStatus === "VERIFIED" ? (
                  <StatusBadge variant="success">Đã xác minh KYC</StatusBadge>
                ) : null}
              </div>
            </section>
          ) : (
            <p className="text-meta text-text-secondary">
              {`Mã đối tác ${userId}`}
            </p>
          )}
          <ReputationDetails summary={query.data} />
        </div>
      ) : null}
    </PublicShell>
  )
}
