import { Link } from "react-router-dom"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import type { NextPayout } from "../api/escrow"
import { escrowErrorMessage, shortContractCode } from "../lib/presentation"

interface NextPayoutsCardProps {
  payouts?: NextPayout[]
  isPending: boolean
  isError: boolean
  error: unknown
  onRetry: () => void
}

export function NextPayoutsCard({
  payouts,
  isPending,
  isError,
  error,
  onRetry,
}: NextPayoutsCardProps) {
  const items = payouts?.slice(0, 5) ?? []

  return (
    <section
      aria-labelledby="next-payouts-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <h2
        id="next-payouts-heading"
        className="text-h2 font-bold text-text-primary"
      >
        Khoản sắp nhận
      </h2>

      {isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-14 w-full" />
          <Skeleton className="h-14 w-full" />
        </div>
      ) : isError ? (
        <ErrorState
          error={error}
          title={escrowErrorMessage(error)}
          onRetry={onRetry}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="payments"
          title="Chưa có khoản sắp nhận"
          description="Khi có đợt giao sắp đến hạn giải ngân hoặc hoàn tiền, khoản dự kiến sẽ hiện tại đây."
        />
      ) : (
        <ul className="divide-y divide-border-soft">
          {items.map((item) => (
            <li
              key={`${item.contractId}-${item.milestoneId}`}
              className="flex flex-col gap-1.5 py-3 first:pt-0 last:pb-0 sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="min-w-0 space-y-0.5">
                <Link
                  to={`/contracts/${encodeURIComponent(item.contractId)}/milestones/${encodeURIComponent(item.milestoneId)}`}
                  className="inline-block whitespace-nowrap font-mono text-body-sm font-semibold text-primary hover:underline"
                >
                  {shortContractCode(item.contractId)}
                </Link>
                {item.expectedAt ? (
                  <p className="whitespace-nowrap text-caption text-text-muted">
                    {vietnamTime(item.expectedAt)}
                  </p>
                ) : null}
              </div>
              <MoneyDisplay amount={item.amount} sign="positive" />
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
