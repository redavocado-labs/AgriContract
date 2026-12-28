import { ErrorState } from "@/shared/ui/error-state"
import { FactGrid } from "@/shared/ui/fact-grid"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import type { EscrowSummary } from "../api/escrow"
import { escrowErrorMessage } from "../lib/presentation"

interface EscrowSummaryCardProps {
  data?: EscrowSummary
  isPending: boolean
  isError: boolean
  error: unknown
  onRetry: () => void
}

export function EscrowSummaryCard({
  data,
  isPending,
  isError,
  error,
  onRetry,
}: EscrowSummaryCardProps) {
  return (
    <section
      aria-labelledby="escrow-summary-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="space-y-1">
        <h2
          id="escrow-summary-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Tổng quan tiền ký quỹ
        </h2>
        <p className="text-caption text-text-secondary">
          Số dư đang giữ và dòng tiền theo tháng dương lịch (giờ Việt Nam).
        </p>
      </div>

      {isPending ? (
        <div className="grid gap-3 sm:grid-cols-3">
          <Skeleton className="h-24 w-full" />
          <Skeleton className="h-24 w-full" />
          <Skeleton className="h-24 w-full" />
        </div>
      ) : isError ? (
        <ErrorState
          error={error}
          title={escrowErrorMessage(error)}
          onRetry={onRetry}
        />
      ) : data ? (
        <FactGrid
          variant="plain"
          columns={3}
          items={[
            {
              label: "Đang giữ trong ký quỹ",
              value: <MoneyDisplay emphasis="inherit" amount={data.locked} />,
              wide: "phone",
            },
            {
              label: "Đã trả bên kia tháng này",
              value: (
                <MoneyDisplay
                  emphasis="inherit"
                  amount={data.releasedThisMonth}
                />
              ),
              wide: "phone",
            },
            {
              label: "Đã nhận tháng này",
              value: (
                <MoneyDisplay
                  emphasis="inherit"
                  amount={data.receivedThisMonth}
                  sign="positive"
                />
              ),
              note: "Gồm cả tiền của bạn được hoàn lại",
              wide: "phone",
            },
          ]}
        />
      ) : null}
    </section>
  )
}
