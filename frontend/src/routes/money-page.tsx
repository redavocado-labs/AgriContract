import {
  EscrowEntriesCard,
  EscrowStatementCard,
  EscrowSummaryCard,
  NextPayoutsCard,
  useMyEscrowSummary,
} from "@/features/escrow"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { PageHeader } from "@/shared/ui/page-header"

export function MoneyPage() {
  const summary = useMyEscrowSummary()

  return (
    <AppPageShell>
      <title>Tiền & ký quỹ — AgriContract</title>
      <PageHeader
        title="Tiền & ký quỹ"
        subtitle="Theo dõi số tiền đang giữ trong ký quỹ, lịch sử dòng tiền và xuất sao kê PDF hoặc CSV."
      />
      <TwoColumn
        aside={
          <>
            <NextPayoutsCard
              payouts={summary.data?.nextPayouts}
              isPending={summary.isPending}
              isError={summary.isError}
              error={summary.error}
              onRetry={() => void summary.refetch()}
            />
            <EscrowStatementCard />
          </>
        }
      >
        <EscrowSummaryCard
          data={summary.data}
          isPending={summary.isPending}
          isError={summary.isError}
          error={summary.error}
          onRetry={() => void summary.refetch()}
        />
        <EscrowEntriesCard />
      </TwoColumn>
    </AppPageShell>
  )
}
