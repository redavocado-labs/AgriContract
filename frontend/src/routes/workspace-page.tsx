import { useState } from "react"
import { Link, Navigate, useNavigate } from "react-router-dom"

import {
  WorkspaceWorkQueue,
  type WorkspaceFilter,
} from "@/features/contracts/components/workspace-work-queue"
import { useContracts } from "@/features/contracts/hooks/use-contracts"
import type { Contract } from "@/features/contracts/types/contract"
import { useOrganizationPermissions } from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { StatTile } from "@/shared/ui/stat-tile"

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

  const contractsQuery = useContracts({ role: activeRole, page: 0 })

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
      [
        "OFFERED",
        "NEGOTIATING",
        "SIGNED",
        "ACTIVATION_FAILED",
        "ACTIVE",
      ].includes(c.status)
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
          note={
            urgentItems.length > 0
              ? "Ưu tiên xử lý trước"
              : "Không có hợp đồng chờ ký"
          }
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
                      <span className="ms text-lg text-primary">
                        {link.icon}
                      </span>
                      <span>{link.label}</span>
                    </span>
                    <span className="ms text-base text-text-muted">
                      chevron_right
                    </span>
                  </Link>
                ))}
              </div>
            </section>
          </>
        }
      >
        <WorkspaceWorkQueue
          activeRole={activeRole}
          isSeller={isSeller}
          filter={filter}
          onFilterChange={setFilter}
          openCount={openItems.length}
          urgentCount={urgentItems.length + signedWaiting.length}
          activeCount={activeItems.length}
          visibleItems={visibleItems}
          isPending={contractsQuery.isPending}
          isError={contractsQuery.isError}
          error={contractsQuery.error}
          onRetry={() => void contractsQuery.refetch()}
        />
      </TwoColumn>
    </AppPageShell>
  )
}
