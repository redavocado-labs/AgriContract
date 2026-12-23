import { Link } from "react-router-dom"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useContractEscrow } from "../hooks/use-escrow"
import {
  DEPOSIT_ROLE_LABELS,
  escrowErrorMessage,
  escrowPositionStatusMeta,
  isContractEscrowNotFound,
} from "../lib/presentation"

export function ContractMoneyTab({
  contractId,
  active,
}: {
  contractId: string
  active: boolean
}) {
  const query = useContractEscrow(contractId, active)

  if (query.isPending) {
    return (
      <div className="space-y-4">
        <Skeleton className="h-28 w-full" />
        <Skeleton className="h-36 w-full" />
        <Skeleton className="h-44 w-full" />
      </div>
    )
  }

  if (query.isError) {
    if (isContractEscrowNotFound(query.error)) {
      return (
        <section className="rounded-lg border border-border bg-surface p-5">
          <EmptyState
            icon="account_balance_wallet"
            title="Chưa có khoản tiền nào"
            description="Chưa có khoản tiền nào. Tiền cọc được khoá sau khi hai bên ký hợp đồng."
          />
        </section>
      )
    }
    return (
      <section className="rounded-lg border border-border bg-surface p-5">
        <ErrorState
          error={query.error}
          title={escrowErrorMessage(query.error)}
          onRetry={() => void query.refetch()}
        />
      </section>
    )
  }

  const data = query.data
  if (!data) return null

  const sortedMilestones = [...data.milestones].sort(
    (a, b) => a.milestoneIndex - b.milestoneIndex
  )

  return (
    <div className="space-y-6">
      <section
        aria-labelledby="contract-money-totals-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <h2
          id="contract-money-totals-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Tổng hợp tiền hợp đồng
        </h2>

        <div className="sm:hidden">
          <KeyValueList
            variant="plain"
            items={[
              {
                label: "Đang giữ",
                value: <MoneyDisplay amount={data.totals.locked} />,
              },
              {
                label: "Đã giải ngân",
                value: (
                  <MoneyDisplay amount={data.totals.released} sign="positive" />
                ),
              },
              {
                label: "Đã hoàn",
                value: <MoneyDisplay amount={data.totals.refunded} />,
              },
            ]}
          />
        </div>

        <div className="hidden gap-4 sm:grid sm:grid-cols-3">
          <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
            <p className="text-caption text-text-secondary">Đang giữ</p>
            <p>
              <MoneyDisplay
                amount={data.totals.locked}
                className="text-body font-bold"
              />
            </p>
          </div>
          <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
            <p className="text-caption text-text-secondary">Đã giải ngân</p>
            <p>
              <MoneyDisplay
                amount={data.totals.released}
                sign="positive"
                className="text-body font-bold"
              />
            </p>
          </div>
          <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
            <p className="text-caption text-text-secondary">Đã hoàn</p>
            <p>
              <MoneyDisplay
                amount={data.totals.refunded}
                className="text-body font-bold"
              />
            </p>
          </div>
        </div>
      </section>

      <section
        aria-labelledby="contract-money-deposits-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <h2
          id="contract-money-deposits-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Tiền cọc hợp đồng
        </h2>

        {data.deposits.length === 0 ? (
          <p className="text-meta text-text-secondary">
            Chưa có khoản cọc nào được ghi nhận.
          </p>
        ) : (
          <ul className="divide-y divide-border-soft">
            {data.deposits.map((deposit) => {
              const statusMeta = escrowPositionStatusMeta(deposit.status)
              return (
                <li
                  key={deposit.role}
                  className="flex flex-col gap-2 py-4 first:pt-0 last:pb-0 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="space-y-1">
                    <p className="text-h3 font-bold text-text-primary">
                      {DEPOSIT_ROLE_LABELS[deposit.role]}
                    </p>
                    <StatusBadge variant={statusMeta.tone}>
                      {statusMeta.label}
                    </StatusBadge>
                  </div>
                  <MoneyDisplay amount={deposit.amount} />
                </li>
              )
            })}
          </ul>
        )}
      </section>

      <section
        aria-labelledby="contract-money-milestones-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <h2
          id="contract-money-milestones-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Tiền theo từng đợt giao
        </h2>

        {sortedMilestones.length === 0 ? (
          <p className="text-meta text-text-secondary">
            Chưa có đợt giao nào được khoá tiền.
          </p>
        ) : (
          <ul className="divide-y divide-border-soft">
            {sortedMilestones.map((milestone) => {
              const statusMeta = escrowPositionStatusMeta(milestone.status)
              const milestoneHref = `/contracts/${encodeURIComponent(contractId)}/milestones/${encodeURIComponent(milestone.milestoneId)}`
              return (
                <li
                  key={milestone.milestoneId}
                  className="grid gap-3 py-4 first:pt-0 last:pb-0 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center"
                >
                  <div className="min-w-0 space-y-1.5">
                    <div className="flex flex-col items-start gap-1.5 sm:flex-row sm:flex-wrap sm:items-center sm:gap-2">
                      <p className="text-h3 font-bold text-text-primary">
                        {`Đợt ${milestone.milestoneIndex}`}
                      </p>
                      <StatusBadge variant={statusMeta.tone}>
                        {statusMeta.label}
                      </StatusBadge>
                    </div>
                    {milestone.lockedAt ? (
                      <p className="whitespace-nowrap text-caption text-text-muted">
                        {`Khoá tiền: ${vietnamTime(milestone.lockedAt)}`}
                      </p>
                    ) : null}
                    {milestone.settledAt ? (
                      <p className="whitespace-nowrap text-caption text-text-muted">
                        {`Tất toán: ${vietnamTime(milestone.settledAt)}`}
                      </p>
                    ) : null}
                  </div>

                  <div className="flex flex-col items-start gap-2 sm:items-end">
                    <MoneyDisplay amount={milestone.amount} />
                    <Link
                      to={milestoneHref}
                      className={cn(
                        buttonVariants({ variant: "outline" }),
                        "w-full sm:w-auto"
                      )}
                    >
                      <span>Xem đợt giao</span>
                    </Link>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </section>
    </div>
  )
}
