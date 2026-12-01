import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { ElevatedRiskPair } from "../api/governance"
import {
  useElevatedRiskPairs,
  useProposeReputationAction,
} from "../hooks/use-reputation-governance"
import { reputationErrorMessage } from "../lib/errors"
import { computeTotalPages, hasPendingProposal } from "../lib/governance"
import { ProposeActionDialog } from "./propose-action-dialog"

export function AmlPairsTab() {
  const toast = useToast()
  const [page, setPage] = useState(0)
  const [target, setTarget] = useState<ElevatedRiskPair | null>(null)
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  const query = useElevatedRiskPairs(page, true)
  const proposeMut = useProposeReputationAction()

  async function handlePropose(reason: string) {
    if (!target) return
    setError("")
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      await proposeMut.mutateAsync({
        input: {
          actionType: "CLEAR_ELEVATED_RISK",
          buyerId: target.buyerId,
          sellerId: target.sellerId,
          reason,
        },
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setTarget(null)
      toast.add({ title: "Đã gửi đề xuất gỡ cờ rủi ro AML", type: "success" })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keyRef.current = undefined
      setError(reputationErrorMessage(failure))
    }
  }

  const rows = query.data?.content ?? []
  const columns: DataTableColumn<ElevatedRiskPair>[] = [
    {
      key: "buyer",
      header: "Bên mua",
      width: "1.2fr",
      render: (row) => <span className="font-mono text-xs">{row.buyerId}</span>,
    },
    {
      key: "seller",
      header: "Bên bán",
      width: "1.2fr",
      render: (row) => <span className="font-mono text-xs">{row.sellerId}</span>,
    },
    {
      key: "firstDetected",
      header: "Phát hiện đầu",
      width: "1fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamTime(row.firstDetectedAt)}
        </span>
      ),
    },
    {
      key: "lastDetected",
      header: "Phát hiện gần nhất",
      width: "1fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamTime(row.lastDetectedAt)}
        </span>
      ),
    },
    {
      key: "reviewDue",
      header: "Ngày tự rà soát (6 tháng)",
      width: "1fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamTime(row.reviewDueAt)}
        </span>
      ),
    },
    {
      key: "count",
      header: "Số HĐ",
      width: "0.5fr",
      align: "right",
      render: (row) => <span className="font-mono">{row.contractCount}</span>,
    },
    {
      key: "action",
      header: "Thao tác",
      width: "1fr",
      align: "right",
      render: (row) =>
        hasPendingProposal(row) ? (
          <StatusBadge variant="warning">Đang chờ duyệt</StatusBadge>
        ) : (
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => {
              setError("")
              keyRef.current = undefined
              setTarget(row)
            }}
          >
            Đề xuất gỡ cờ
          </Button>
        ),
    },
  ]

  const totalPages = query.data
    ? computeTotalPages(query.data.totalElements, query.data.size)
    : 1

  return (
    <div className="space-y-4">
      <Banner variant="info">
        Cờ rủi ro AML chỉ hiển thị cho Vận hành và Trọng tài (không hiển thị cho
        bên mua/bên bán) và không chặn giao dịch.
      </Banner>

      {query.isPending ? (
        <Skeleton className="h-64" />
      ) : query.isError ? (
        <Banner
          variant="danger"
          actionLabel="Thử lại"
          onAction={() => void query.refetch()}
        >
          {reputationErrorMessage(query.error)}
        </Banner>
      ) : rows.length === 0 ? (
        <EmptyState
          title="Không có cặp đối tác đang gắn cờ AML"
          description="Khi phát hiện mẫu hợp đồng bất thường, cặp buyer–seller sẽ xuất hiện ở đây."
        />
      ) : (
        <>
          <DataTable
            className="hidden md:block"
            columns={columns}
            rows={rows}
            rowKey={(row) => `${row.buyerId}:${row.sellerId}`}
          />
          <div className="space-y-3 md:hidden">
            {rows.map((row) => (
              <div
                key={`${row.buyerId}:${row.sellerId}`}
                className="space-y-3 rounded-md border border-border bg-surface p-4"
              >
                <RecordCard
                  className="border-0 p-0"
                  code={`Mua ${row.buyerId.slice(0, 8)} / Bán ${row.sellerId.slice(0, 8)}`}
                  subtitle={`${row.contractCount} hợp đồng trong cụm`}
                  badge={
                    hasPendingProposal(row) ? (
                      <StatusBadge variant="warning">Đang chờ duyệt</StatusBadge>
                    ) : undefined
                  }
                  rows={[
                    {
                      label: "Phát hiện đầu",
                      value: vietnamTime(row.firstDetectedAt),
                    },
                    {
                      label: "Phát hiện gần nhất",
                      value: vietnamTime(row.lastDetectedAt),
                    },
                    {
                      label: "Ngày tự rà soát",
                      value: vietnamTime(row.reviewDueAt),
                    },
                  ]}
                />
                {!hasPendingProposal(row) && (
                  <div className="border-t border-border pt-3">
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      onClick={() => {
                        setError("")
                        keyRef.current = undefined
                        setTarget(row)
                      }}
                    >
                      Đề xuất gỡ cờ
                    </Button>
                  </div>
                )}
              </div>
            ))}
          </div>
          {totalPages > 1 && (
            <Pagination
              page={page + 1}
              totalPages={totalPages}
              onPageChange={(next) => setPage(next - 1)}
            />
          )}
        </>
      )}

      <ProposeActionDialog
        key={target ? `${target.buyerId}:${target.sellerId}` : "closed"}
        open={target !== null}
        onOpenChange={(open) => !open && setTarget(null)}
        title="Đề xuất gỡ cờ rủi ro AML"
        targetSummary={
          target ? `Mua ${target.buyerId} / Bán ${target.sellerId}` : ""
        }
        confirmLabel="Gửi đề xuất gỡ cờ"
        busy={proposeMut.isPending}
        error={error}
        onSubmit={(reason) => void handlePropose(reason)}
      />
    </div>
  )
}
