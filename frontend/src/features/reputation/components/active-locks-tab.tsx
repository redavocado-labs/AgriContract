import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { RecordCard } from "@/shared/ui/record-card"
import { SearchInput } from "@/shared/ui/search-input"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { ReputationActiveLock } from "../api/governance"
import {
  useActiveReputationLocks,
  useProposeReputationAction,
} from "../hooks/use-reputation-governance"
import { reputationErrorMessage } from "../lib/errors"
import { computeTotalPages, hasPendingProposal } from "../lib/governance"
import { ProposeActionDialog } from "./propose-action-dialog"

const roleLabel = { BUYER: "Bên mua", SELLER: "Bên bán" } as const

export function ActiveLocksTab() {
  const toast = useToast()
  const [userFilter, setUserFilter] = useState("")
  const [page, setPage] = useState(0)
  const [target, setTarget] = useState<ReputationActiveLock | null>(null)
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  const query = useActiveReputationLocks(userFilter, page, true)
  const proposeMut = useProposeReputationAction()

  async function handlePropose(reason: string) {
    if (!target) return
    setError("")
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      await proposeMut.mutateAsync({
        input: {
          actionType: "UNLOCK_EARLY",
          lockEntryId: target.lockEntryId,
          reason,
        },
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setTarget(null)
      toast.add({ title: "Đã gửi đề xuất gỡ khoá uy tín sớm", type: "success" })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keyRef.current = undefined
      setError(reputationErrorMessage(failure))
    }
  }

  const rows = query.data?.content ?? []
  const columns: DataTableColumn<ReputationActiveLock>[] = [
    {
      key: "user",
      header: "Người dùng",
      width: "1.3fr",
      render: (row) => <ContentHashDisplay hash={row.userId} className="text-caption" />,
    },
    {
      key: "role",
      header: "Vai trò bị phạt",
      width: "0.8fr",
      render: (row) => roleLabel[row.penalizedRole],
    },
    {
      key: "lockedAt",
      header: "Bắt đầu khoá",
      width: "1.1fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamDateTimeShort(row.lockedAt)}
        </span>
      ),
    },
    {
      key: "lockedUntil",
      header: "Khoá tới",
      width: "1.1fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamDateTimeShort(row.lockedUntil)}
        </span>
      ),
    },
    {
      key: "decision",
      header: "Mã quyết định",
      width: "1.2fr",
      render: (row) =>
        row.remedyDecisionId ? (
          <ContentHashDisplay
            hash={row.remedyDecisionId}
            className="text-caption"
          />
        ) : (
          "—"
        ),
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
            Đề xuất gỡ sớm
          </Button>
        ),
    },
  ]

  const totalPages = query.data
    ? computeTotalPages(query.data.totalElements, query.data.size)
    : 1

  return (
    <div className="space-y-4">
      <div className="max-w-md">
        <SearchInput
          aria-label="Lọc theo mã người dùng"
          placeholder="Lọc theo mã người dùng"
          value={userFilter}
          onChange={(event) => {
            setUserFilter(event.target.value)
            setPage(0)
          }}
        />
      </div>

      {query.isPending ? (
        <SkeletonPanel className="h-64" />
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
          title="Không có khoá uy tín nào đang hiệu lực"
          description="Danh sách khoá uy tín khớp bộ lọc hiện đang trống."
        />
      ) : (
        <>
          <DataTable
            className="hidden md:block"
            columns={columns}
            rows={rows}
            rowKey={(row) => row.lockEntryId}
          />
          <div className="space-y-3 md:hidden">
            {rows.map((row) => (
              <div
                key={row.lockEntryId}
                className="space-y-3 rounded-md border border-border bg-surface p-4"
              >
                <RecordCard
                  className="border-0 p-0"
                  code={<ContentHashDisplay hash={row.userId} />}
                  subtitle={`${roleLabel[row.penalizedRole]} · Khoá ${row.lockEntryId.slice(0, 8)}`}
                  badge={
                    hasPendingProposal(row) ? (
                      <StatusBadge variant="warning">Đang chờ duyệt</StatusBadge>
                    ) : undefined
                  }
                  rows={[
                    { label: "Bắt đầu khoá", value: vietnamDateTimeShort(row.lockedAt) },
                    { label: "Khoá tới", value: vietnamDateTimeShort(row.lockedUntil) },
                    {
                      label: "Mã quyết định",
                      value: row.remedyDecisionId?.slice(0, 8) ?? "—",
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
                      Đề xuất gỡ sớm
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
        key={target?.lockEntryId ?? "closed"}
        open={target !== null}
        onOpenChange={(open) => !open && setTarget(null)}
        title="Đề xuất gỡ khoá uy tín sớm"
        targetSummary={
          target ? `${roleLabel[target.penalizedRole]} ${target.userId.slice(0, 8)} · khoá ${target.lockEntryId.slice(0, 8)}` : ""
        }
        confirmLabel="Gửi đề xuất gỡ sớm"
        busy={proposeMut.isPending}
        error={error}
        onSubmit={(reason) => void handlePropose(reason)}
      />
    </div>
  )
}
