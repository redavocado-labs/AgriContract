import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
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
        <>
          {/* M-01: vertical label/value list on phones instead of 3 side-by-side tiles */}
          <div className="space-y-2 sm:hidden">
            <KeyValueList
              variant="plain"
              items={[
                {
                  label: "Đang giữ trong ký quỹ",
                  value: <MoneyDisplay amount={data.locked} />,
                },
                {
                  label: "Đã trả bên kia tháng này",
                  value: <MoneyDisplay amount={data.releasedThisMonth} />,
                },
                {
                  label: "Đã nhận tháng này",
                  value: (
                    <MoneyDisplay
                      amount={data.receivedThisMonth}
                      sign="positive"
                    />
                  ),
                },
              ]}
            />
            <p className="text-caption text-text-muted">
              Đã nhận tháng này: Gồm cả tiền của bạn được hoàn lại.
            </p>
          </div>

          <div className="hidden gap-4 sm:grid sm:grid-cols-3">
            <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
              <p className="text-caption text-text-secondary">
                Đang giữ trong ký quỹ
              </p>
              <p>
                <MoneyDisplay amount={data.locked} className="text-body font-bold" />
              </p>
            </div>
            <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
              <p className="text-caption text-text-secondary">
                Đã trả bên kia tháng này
              </p>
              <p>
                <MoneyDisplay
                  amount={data.releasedThisMonth}
                  className="text-body font-bold"
                />
              </p>
            </div>
            <div className="space-y-1.5 rounded-md bg-surface-subtle p-4">
              <p className="text-caption text-text-secondary">
                Đã nhận tháng này
              </p>
              <p>
                <MoneyDisplay
                  amount={data.receivedThisMonth}
                  sign="positive"
                  className="text-body font-bold"
                />
              </p>
              <p className="text-caption text-text-muted">
                Gồm cả tiền của bạn được hoàn lại
              </p>
            </div>
          </div>
        </>
      ) : null}
    </section>
  )
}
