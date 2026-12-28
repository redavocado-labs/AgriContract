import { Link } from "react-router-dom"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { Contract } from "@/features/contracts"
import { displayKg } from "../lib/milestone-consent"
import { fundingLabel } from "../lib/presentation"
import { MilestoneBadge, Panel } from "./milestone-parts"

/** The delivery batches of an ACTIVE (or later) contract, each opening its milestone page. */
export function ContractMilestones({ contract }: { contract: Contract }) {
  if (!contract.milestones.length) return null
  const milestones = [...contract.milestones].sort(
    (a, b) => a.milestoneIndex - b.milestoneIndex
  )
  return (
    <Panel
      title="Đợt giao"
      description="Mỗi đợt được khoá tiền, cân, nhận và tất toán riêng."
    >
      <ul className="-mx-4 -mb-4 divide-y divide-border-soft border-t border-border-soft sm:-mx-5 sm:-mb-5">
        {milestones.map((m) => (
          <li key={m.milestoneId}>
            <Link
              to={`/contracts/${encodeURIComponent(contract.id)}/milestones/${encodeURIComponent(m.milestoneId)}`}
              className="grid grid-cols-[minmax(0,1fr)_20px] items-center gap-x-4 gap-y-1 px-4 py-3 transition-colors hover:bg-surface-subtle sm:grid-cols-[minmax(0,1fr)_auto_20px] sm:px-5"
            >
              <div className="min-w-0 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-body-sm font-bold text-text-primary">
                    {`Đợt ${m.milestoneIndex}`}
                  </span>
                  <MilestoneBadge status={m.status} />
                </div>
                <div className="text-caption text-text-secondary tabular-nums">
                  {`${displayKg(m.committedQuantity)} kg · Hạn giao ${vietnamTime(m.effectiveDeliveryDeadline)}`}
                </div>
                {m.fundingStatus === "FUNDING_FAILED" ? (
                  <div className="text-caption font-semibold text-danger">
                    {m.fundingCure?.status === "BREACH_DECIDED"
                      ? "Khoá tiền thất bại, bên mua đã quá hạn"
                      : m.fundingCure?.status === "PAUSED"
                        ? "Khoá tiền thất bại, tạm dừng do lỗi hệ thống"
                        : "Khoá tiền đợt thất bại"}
                  </div>
                ) : null}
              </div>
              <div className="row-start-2 text-meta font-semibold text-text-primary sm:row-start-auto sm:text-right">
                {m.batchAmount ? (
                  <MoneyDisplay amount={m.batchAmount} emphasis="inherit" />
                ) : (
                  <span className="font-normal text-text-secondary">
                    {fundingLabel[m.fundingStatus]}
                  </span>
                )}
              </div>
              <span
                className="ms col-start-2 row-span-2 row-start-1 text-xl text-text-muted sm:col-start-auto sm:row-span-1 sm:row-start-auto"
                aria-hidden="true"
              >
                chevron_right
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </Panel>
  )
}
