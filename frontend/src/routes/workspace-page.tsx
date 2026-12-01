import { Link, useNavigate } from "react-router-dom"

import { useContracts } from "@/features/contracts/hooks/use-contracts"
import { decimalMoney } from "@/features/contracts/types/presentation"
import { useOrganizationPermissions } from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { ActionRow } from "@/shared/ui/action-row"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"

export function WorkspacePage() {
  const { roles } = useAuthStore()
  const navigate = useNavigate()
  const { canCreateOrSign } = useOrganizationPermissions()

  const isSeller = roles.includes("SELLER")
  const isBuyer = roles.includes("BUYER")
  const activeRole = isBuyer ? "BUYER" : "SELLER"

  // TODO(api): replace with listMyContractTasks + getMyEscrowSummary once live.
  const contractsQuery = useContracts(activeRole, "", 0)
  const items = contractsQuery.data?.content ?? []
  const actionable = items.filter((c) =>
    ["OFFERED", "NEGOTIATING", "SIGNED", "ACTIVE"].includes(c.status)
  )

  const titleText = `Hôm nay có ${actionable.length} việc đến lượt bạn`
  const primaryAction = isSeller ? (
    <Button size="lg" onClick={() => navigate("/seller/listings")}>
      <span>Đăng tin bán mới</span>
    </Button>
  ) : (
    <Button size="lg" onClick={() => navigate("/listings")}>
      <span>Tìm hàng</span>
    </Button>
  )

  const totalActiveValue = actionable.reduce((sum, item) => {
    const val = decimalMoney(item.terms.totalContractValue)
    return sum + (val ? Number(val) : 0)
  }, 0)

  return (
    <AppPageShell crumbs={[{ label: "Không gian làm việc" }]}>
      <title>Không gian làm việc — AgriContract</title>

      <PageHeader
        title={titleText}
        subtitle="Tổng hợp việc cần xử lý theo hạn gần nhất."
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

      <TwoColumn
        aside={
          <>
            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                Tiền trong tháng
              </h2>
              <KeyValueList
                items={[
                  {
                    label: "Đang khoá ký quỹ",
                    value: <MoneyDisplay amount={totalActiveValue} sign="neutral" />,
                    tone: "locked",
                  },
                  {
                    label: "Hợp đồng đang chạy",
                    value: `${actionable.length} hợp đồng`,
                  },
                ]}
              />
            </section>

            <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
              <h2 className="text-h2 font-bold text-text-primary">
                14 ngày tới
              </h2>
              <p className="text-meta text-text-secondary">
                Lịch giao hàng và hạn xác nhận đợt tiếp theo sẽ hiển thị khi có đợt đang mở.
              </p>
            </section>
          </>
        }
      >
        <section className="overflow-hidden rounded-lg border border-border bg-surface">
          <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center border-b border-border-soft px-5 py-4">
            <h2 className="text-h2 font-bold text-text-primary">
              Việc cần làm
            </h2>
            <Link
              to="/contracts"
              className="text-meta font-semibold text-primary hover:underline"
            >
              Xem tất cả hợp đồng
            </Link>
          </div>

          {contractsQuery.isPending ? (
            <div className="space-y-3 p-5" role="status" aria-label="Đang tải việc cần làm">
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
          ) : actionable.length === 0 ? (
            <div className="p-5">
              <EmptyState
                icon="task_alt"
                title="Không có việc nào đến lượt bạn."
                description="Khi có hợp đồng chờ ký, cân hàng hoặc xác nhận đợt giao, công việc sẽ hiện ở đây."
                actionLabel={isSeller ? "Xem hợp đồng" : "Tìm nguồn hàng"}
                onAction={() => navigate(isSeller ? "/contracts" : "/listings")}
              />
            </div>
          ) : (
            <div className="divide-y divide-border-soft">
              {actionable.map((item) => {
                const partner =
                  (activeRole === "BUYER" ? item.sellerName : item.buyerName) ??
                  "Đối tác"
                const needsSign =
                  item.status === "OFFERED" || item.status === "NEGOTIATING"
                return (
                  <ActionRow
                    key={item.id}
                    lead={
                      <span className="ms text-xl">
                        {needsSign ? "draw" : "description"}
                      </span>
                    }
                    title={`HĐ ${item.id.slice(0, 8)} · ${partner}`}
                    badge={
                      needsSign
                        ? "Đang đàm phán"
                        : item.status === "SIGNED"
                          ? "Đã ký, chờ khoá cọc"
                          : "Đang thực hiện"
                    }
                    tone={
                      needsSign
                        ? "info"
                        : item.status === "SIGNED"
                          ? "locked"
                          : "success"
                    }
                    cta={needsSign ? "Xem & ký" : "Mở hợp đồng"}
                    ctaVariant={needsSign ? "default" : "outline"}
                    to={`/contracts/${encodeURIComponent(item.id)}`}
                    highlight={needsSign}
                  />
                )
              })}
            </div>
          )}
        </section>
      </TwoColumn>
    </AppPageShell>
  )
}
