import { useState } from "react"
import { Link, Navigate, useNavigate } from "react-router-dom"

import { useContracts } from "@/features/contracts/hooks/use-contracts"
import type { Contract } from "@/features/contracts/types/contract"
import { useOrganizationPermissions } from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"

type WorkspaceFilter = "all" | "urgent" | "active"

const STATUS_PRIORITY: Record<string, number> = {
  OFFERED: 0,
  NEGOTIATING: 1,
  SIGNED: 2,
  ACTIVATION_FAILED: 3,
  ACTIVE: 4,
  SETTLED: 5,
}

function sortByUrgency(contracts: Contract[]) {
  return [...contracts].sort(
    (a, b) => (STATUS_PRIORITY[a.status] ?? 9) - (STATUS_PRIORITY[b.status] ?? 9)
  )
}

export function WorkspacePage() {
  const { roles } = useAuthStore()
  const navigate = useNavigate()
  const { canCreateOrSign } = useOrganizationPermissions()
  const [filter, setFilter] = useState<WorkspaceFilter>("all")

  const isSeller = roles.includes("SELLER")
  const isBuyer = roles.includes("BUYER")
  const isParty = isBuyer || isSeller
  const activeRole = isBuyer ? "BUYER" : "SELLER"

  const contractsQuery = useContracts(activeRole, "", 0)

  if (!isParty) {
    const target = roles.includes("OPERATOR")
      ? "/operations"
      : roles.includes("ADMIN")
        ? "/admin/audit"
        : roles.includes("ARBITRATOR")
          ? "/disputes"
          : roles.includes("INSPECTOR")
            ? "/inspections"
            : "/account"
    return <Navigate to={target} replace />
  }
  const items = contractsQuery.data?.content ?? []

  const urgentItems = items.filter(
    (c) => c.status === "OFFERED" || c.status === "NEGOTIATING"
  )
  const signedWaiting = items.filter((c) => c.status === "SIGNED")
  const activeItems = items.filter((c) => c.status === "ACTIVE")
  const settledItems = items.filter((c) => c.status === "SETTLED")

  const openItems = sortByUrgency(
    items.filter((c) =>
      ["OFFERED", "NEGOTIATING", "SIGNED", "ACTIVATION_FAILED", "ACTIVE"].includes(
        c.status
      )
    )
  )

  const visibleItems =
    filter === "urgent"
      ? sortByUrgency([...urgentItems, ...signedWaiting])
      : filter === "active"
        ? activeItems
        : openItems

  const titleText =
    urgentItems.length > 0
      ? `Có ${urgentItems.length} hợp đồng cần bạn xem & ký`
      : activeItems.length > 0
        ? `Đang theo dõi ${activeItems.length} hợp đồng đang thực hiện`
        : "Không gian làm việc"

  const primaryAction = isSeller ? (
    <Button size="lg" onClick={() => navigate("/seller/listings")}>
      <span>Đăng tin bán mới</span>
    </Button>
  ) : (
    <Button size="lg" onClick={() => navigate("/listings")}>
      <span>Tìm nguồn hàng</span>
    </Button>
  )

  const quickLinks = isSeller
    ? [
        { label: "Đăng tin bán mới", to: "/seller/listings", icon: "storefront" },
        { label: "Quản lý lô đất & EUDR", to: "/seller/plots", icon: "map" },
        { label: "Tất cả hợp đồng", to: "/contracts", icon: "description" },
        { label: "Hồ sơ doanh nghiệp", to: "/account", icon: "domain" },
      ]
    : [
        { label: "Sàn nguồn hàng", to: "/listings", icon: "storefront" },
        { label: "Bảng giá tham khảo", to: "/prices", icon: "trending_up" },
        { label: "Tất cả hợp đồng", to: "/contracts", icon: "description" },
        { label: "Hồ sơ doanh nghiệp", to: "/account", icon: "domain" },
      ]

  return (
    <AppPageShell>
      <title>Không gian làm việc — AgriContract</title>

      <PageHeader
        title={titleText}
        subtitle={`Ưu tiên hợp đồng chờ ký lên đầu · Vai trò hiện tại: ${activeRole === "BUYER" ? "Bên mua" : "Bên bán"}.`}
        action={primaryAction}
      />

      {!canCreateOrSign ? (
        <NextStep
          tone="warn"
          heading="Hồ sơ doanh nghiệp chưa hoàn tất xác minh"
          detail="Bạn cần xác minh hồ sơ doanh nghiệp trước khi ký hoặc gửi đề nghị hợp đồng."
          cta="Xem hồ sơ doanh nghiệp"
          to="/account"
        />
      ) : null}

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatTile
          label="Cần xem & ký"
          value={String(urgentItems.length)}
          tone={urgentItems.length > 0 ? "warn" : "ok"}
          note={urgentItems.length > 0 ? "Ưu tiên xử lý trước" : "Không có hợp đồng chờ ký"}
        />
        <StatTile
          label="Chờ khoá cọc"
          value={String(signedWaiting.length)}
          tone={signedWaiting.length > 0 ? "locked" : undefined}
          note="Đã ký đủ 2 bên"
        />
        <StatTile
          label="Đang thực hiện"
          value={String(activeItems.length)}
          tone="primary"
          note="Theo dõi các đợt giao"
        />
        <StatTile
          label="Đã hoàn tất"
          value={String(settledItems.length)}
          tone="ok"
          note={`Trên tổng ${items.length} hợp đồng`}
        />
      </div>

      <TwoColumn
        aside={
          <>
            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h3 font-bold text-text-primary">
                Tổng quan hợp đồng
              </h2>
              <KeyValueList
                variant="plain"
                items={[
                  {
                    label: "Chờ đàm phán / ký",
                    value: `${urgentItems.length} hợp đồng`,
                    tone: urgentItems.length > 0 ? "warn" : "default",
                  },
                  {
                    label: "Chờ khoá cọc",
                    value: `${signedWaiting.length} hợp đồng`,
                    tone: signedWaiting.length > 0 ? "locked" : "default",
                  },
                  {
                    label: "Đang thực hiện",
                    value: `${activeItems.length} hợp đồng`,
                    tone: "primary",
                  },
                  {
                    label: "Đã hoàn tất",
                    value: `${settledItems.length} hợp đồng`,
                    tone: "ok",
                  },
                ]}
              />
            </section>

            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h3 font-bold text-text-primary">
                Truy cập nhanh
              </h2>
              <div className="divide-y divide-border-soft">
                {quickLinks.map((link) => (
                  <Link
                    key={link.to}
                    to={link.to}
                    className="flex min-h-11 items-center justify-between gap-3 py-2 text-meta font-medium text-text-primary transition-colors hover:text-primary"
                  >
                    <span className="flex items-center gap-2.5">
                      <span className="ms text-lg text-primary">{link.icon}</span>
                      <span>{link.label}</span>
                    </span>
                    <span className="ms text-base text-text-muted">chevron_right</span>
                  </Link>
                ))}
              </div>
            </section>
          </>
        }
      >
        <section className="overflow-hidden rounded-lg border border-border bg-surface">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border-soft px-5 py-4">
            <div className="space-y-0.5">
              <h2 className="text-h2 font-bold text-text-primary">
                Danh sách công việc
              </h2>
              <p className="text-caption text-text-secondary">
                Hợp đồng chờ ký được đưa lên đầu để bạn xử lý trước.
              </p>
            </div>
            <SegmentedControl
              aria-label="Lọc danh sách công việc"
              value={filter}
              onChange={(next) => setFilter(next as WorkspaceFilter)}
              options={[
                { key: "all", label: `Tất cả (${openItems.length})` },
                {
                  key: "urgent",
                  label: `Cần ký (${urgentItems.length + signedWaiting.length})`,
                },
                { key: "active", label: `Đang chạy (${activeItems.length})` },
              ]}
            />
          </div>

          {contractsQuery.isPending ? (
            <div
              className="space-y-3 p-5"
              role="status"
              aria-label="Đang tải việc cần làm"
            >
              <Skeleton className="h-20" />
              <Skeleton className="h-20" />
            </div>
          ) : contractsQuery.isError ? (
            <div className="p-5">
              <ErrorState
                error={contractsQuery.error}
                title="Chưa tải được danh sách việc cần làm"
                onRetry={() => void contractsQuery.refetch()}
              />
            </div>
          ) : visibleItems.length === 0 ? (
            <div className="p-5">
              <EmptyState
                icon="task_alt"
                title="Không có hợp đồng nào trong mục này."
                description="Khi có hợp đồng chờ ký, khoá cọc hoặc giao hàng, công việc sẽ hiện ở đây."
                actionLabel={isSeller ? "Xem hợp đồng" : "Tìm nguồn hàng"}
                onAction={() => navigate(isSeller ? "/contracts" : "/listings")}
              />
            </div>
          ) : (
            <div className="divide-y divide-border-soft">
              {visibleItems.map((item) => {
                const partner =
                  (activeRole === "BUYER" ? item.sellerName : item.buyerName) ??
                  "Đối tác"
                const needsSign =
                  item.status === "OFFERED" || item.status === "NEGOTIATING"
                const milestoneCount = item.milestones.length
                const metaParts = [
                  item.productName,
                  milestoneCount > 0 ? `${milestoneCount} đợt giao` : null,
                ].filter(Boolean)

                return (
                  <ActionRow
                    key={item.id}
                    lead={
                      <span className="ms text-xl">
                        {needsSign ? "draw" : "description"}
                      </span>
                    }
                    title={`HĐ ${item.id.slice(0, 8)} · ${partner}`}
                    meta={metaParts.length > 0 ? metaParts.join(" · ") : undefined}
                    badge={
                      needsSign
                        ? "Chờ xem & ký"
                        : item.status === "SIGNED"
                          ? "Đã ký · Chờ khoá cọc"
                          : item.status === "ACTIVATION_FAILED"
                            ? "Lỗi khoá cọc"
                            : "Đang thực hiện"
                    }
                    tone={
                      needsSign
                        ? "warning"
                        : item.status === "SIGNED"
                          ? "locked"
                          : item.status === "ACTIVATION_FAILED"
                            ? "danger"
                            : "success"
                    }
                    cta={needsSign ? "Xem & ký" : "Mở hợp đồng"}
                    ctaVariant={needsSign ? "default" : "outline"}
                    to={
                      needsSign
                        ? `/contracts/${encodeURIComponent(item.id)}?tab=sign`
                        : `/contracts/${encodeURIComponent(item.id)}`
                    }
                  />
                )
              })}
            </div>
          )}

          {openItems.length > 0 ? (
            <div className="border-t border-border-soft bg-surface-subtle px-5 py-3 text-right">
              <Link
                to="/contracts"
                className="text-meta font-semibold text-primary hover:underline"
              >
                Xem toàn bộ danh sách hợp đồng →
              </Link>
            </div>
          ) : null}
        </section>
      </TwoColumn>
    </AppPageShell>
  )
}
