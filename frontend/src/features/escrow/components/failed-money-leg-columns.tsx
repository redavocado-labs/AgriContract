import type { AppRole } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import type { DataTableColumn } from "@/shared/ui/data-table"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { FailedMoneyLeg, FailedMoneyLegKind } from "../api/failed-legs"
import { getFailedMoneyLegActions } from "../lib/available-actions"
import {
  failedLegKindMeta,
  failedLegReasonLabel,
} from "../lib/failed-legs-presentation"
import { shortContractCode } from "../lib/presentation"

export type RetryableLeg = FailedMoneyLeg & {
  kind: Extract<FailedMoneyLegKind, "DEPOSIT_LOCK" | "REMEDY_LEG">
}

export function buildFailedMoneyLegColumns(options: {
  normalizedHighlight: string | null
  viewerRoles: readonly AppRole[]
  onSelectRetry: (leg: RetryableLeg) => void
}): DataTableColumn<FailedMoneyLeg>[] {
  const { normalizedHighlight, viewerRoles, onSelectRetry } = options

  return [
    {
      key: "kind",
      header: "Loại lệnh",
      width: "minmax(140px, 0.9fr)",
      render: (row) => {
        const meta = failedLegKindMeta(row.kind)
        return <StatusBadge variant={meta.tone}>{meta.label}</StatusBadge>
      },
    },
    {
      key: "contract",
      header: "Hợp đồng",
      width: "minmax(170px, 1.1fr)",
      render: (row) => {
        const isHighlighted =
          normalizedHighlight !== null &&
          row.contractId.toLowerCase() === normalizedHighlight
        const partyNames = [row.buyerOrgName, row.sellerOrgName].filter(
          (name): name is string => Boolean(name && name.trim())
        )
        return (
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="whitespace-nowrap font-mono font-semibold text-text-primary">
                {shortContractCode(row.contractId)}
              </span>
              {isHighlighted ? (
                <StatusBadge variant="info">Từ email</StatusBadge>
              ) : null}
            </div>
            {partyNames.length > 0 ? (
              <p className="text-caption text-text-secondary">
                {partyNames.join(" · ")}
              </p>
            ) : null}
          </div>
        )
      },
    },
    {
      key: "amount",
      header: "Số tiền",
      width: "minmax(160px, 0.9fr)",
      align: "right",
      render: (row) => <MoneyDisplay amount={row.amount} />,
    },
    {
      key: "attempts",
      header: "Số lần thử",
      width: "minmax(96px, 0.6fr)",
      align: "right",
      render: (row) => (
        <span className="whitespace-nowrap tabular-nums text-text-primary">
          {`${row.failedAttempts} lần`}
        </span>
      ),
    },
    {
      key: "nextAttempt",
      header: "Tự thử lại lúc",
      width: "minmax(170px, 1fr)",
      render: (row) => (
        <span className="whitespace-nowrap text-caption text-text-secondary">
          {row.nextAttemptAt
            ? vietnamTime(row.nextAttemptAt)
            : "Hết lượt tự động"}
        </span>
      ),
    },
    {
      key: "reason",
      header: "Nguyên nhân",
      width: "minmax(180px, 1.2fr)",
      render: (row) => (
        <span className="text-caption text-text-secondary">
          {failedLegReasonLabel(row.failureReason)}
        </span>
      ),
    },
    {
      key: "action",
      header: "Thao tác",
      width: "minmax(160px, 0.9fr)",
      align: "right",
      render: (row) => {
        const actions = getFailedMoneyLegActions(row, viewerRoles)
        if (actions.canRetryDepositLock || actions.canRetryRemedyLegs) {
          return (
            <Button
              type="button"
              variant="outline"
              onClick={() => onSelectRetry(row as RetryableLeg)}
            >
              <span>Gửi lại</span>
            </Button>
          )
        }
        if (actions.showAutoRetryNote) {
          return (
            <span className="text-caption text-text-secondary">
              Hệ thống tự gửi lại lệnh này.
            </span>
          )
        }
        return <span className="text-caption text-text-muted">—</span>
      },
    },
  ]
}
