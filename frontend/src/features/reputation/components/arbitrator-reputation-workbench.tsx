import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import type { ReputationAction } from "../api/governance"
import {
  useDecideReputationAction,
  useReputationActions,
} from "../hooks/use-reputation-governance"
import { reputationErrorMessage } from "../lib/errors"
import {
  ACTION_TYPE_LABEL,
  computeTotalPages,
  formatActionTarget,
} from "../lib/governance"

export function ArbitratorReputationWorkbench() {
  const toast = useToast()
  const [page, setPage] = useState(0)
  const query = useReputationActions({ status: "PROPOSED", page }, true)
  const decideMut = useDecideReputationAction()

  const [decisionState, setDecisionState] = useState<{
    action: ReputationAction
    decision: "approve" | "reject"
  } | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  function openDecision(
    action: ReputationAction,
    decision: "approve" | "reject"
  ) {
    setDecisionState({ action, decision })
    setNote("")
    setError("")
    keyRef.current = undefined
  }

  async function handleSubmitDecision(event: React.FormEvent) {
    event.preventDefault()
    if (!decisionState) return
    setError("")
    if (!note.trim()) {
      setError("Vui lòng nhập ghi chú quyết định.")
      return
    }
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      await decideMut.mutateAsync({
        actionId: decisionState.action.actionId,
        decision: decisionState.decision,
        note: note.trim(),
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setDecisionState(null)
      toast.add({
        title:
          decisionState.decision === "approve"
            ? "Đã duyệt đề xuất quản trị uy tín"
            : "Đã từ chối đề xuất quản trị uy tín",
        type: "success",
      })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keyRef.current = undefined
      setError(reputationErrorMessage(failure, "decision"))
    }
  }

  if (query.isPending) return <Skeleton className="h-64" />
  if (query.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void query.refetch()}
      >
        {reputationErrorMessage(query.error)}
      </Banner>
    )

  const rows = query.data?.content ?? []
  if (rows.length === 0)
    return (
      <EmptyState
        icon="task_alt"
        title="Không có đề xuất uy tín chờ duyệt"
        description="Khi bộ phận vận hành đề xuất gỡ khoá uy tín sớm hoặc gỡ cờ AML, yêu cầu sẽ hiện ở đây."
      />
    )

  const totalPages = computeTotalPages(
    query.data.totalElements,
    query.data.size
  )

  return (
    <div className="space-y-4">
      <div className="space-y-3">
        {rows.map((action) => (
          <article
            key={action.actionId}
            className="space-y-4 rounded-md border border-border bg-surface p-4"
          >
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div className="space-y-1">
                <h2 className="text-base font-medium text-text-primary">
                  {ACTION_TYPE_LABEL[action.actionType]}
                </h2>
                <p className="font-mono text-xs text-text-secondary">
                  {formatActionTarget(action)}
                </p>
              </div>
              <StatusBadge variant="warning">Chờ duyệt</StatusBadge>
            </div>

            <KeyValueList
              items={[
                {
                  label: "Người đề xuất (Điều phối viên)",
                  stackOnNarrow: true,
                  value: (
                    <span className="font-mono text-xs">
                      {action.proposedBy}
                    </span>
                  ),
                },
                {
                  label: "Thời điểm đề xuất",
                  value: vietnamTime(action.proposedAt),
                },
                {
                  label: "Lý do đề xuất",
                  stackOnNarrow: true,
                  value: action.reason,
                },
              ]}
            />

            <div className="flex flex-wrap justify-end gap-2 border-t border-border pt-3">
              <Button
                type="button"
                variant="outline"
                onClick={() => openDecision(action, "reject")}
              >
                Từ chối
              </Button>
              <Button
                type="button"
                onClick={() => openDecision(action, "approve")}
              >
                Duyệt đề xuất
              </Button>
            </div>
          </article>
        ))}
      </div>

      {totalPages > 1 && (
        <Pagination
          page={page + 1}
          totalPages={totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      )}

      <Modal
        open={decisionState !== null}
        onOpenChange={(open) =>
          !decideMut.isPending && !open && setDecisionState(null)
        }
        title={
          decisionState?.decision === "approve"
            ? "Duyệt đề xuất quản trị uy tín?"
            : "Từ chối đề xuất quản trị uy tín?"
        }
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={decideMut.isPending}
              onClick={() => setDecisionState(null)}
            >
              Huỷ
            </Button>
            <Button
              type="submit"
              form="reputation-decision-form"
              variant={
                decisionState?.decision === "reject"
                  ? "destructive-solid"
                  : "default"
              }
              disabled={decideMut.isPending || !note.trim()}
            >
              {decideMut.isPending
                ? "Đang xử lý…"
                : decisionState?.decision === "approve"
                  ? "Xác nhận duyệt"
                  : "Xác nhận từ chối"}
            </Button>
          </>
        }
      >
        <form
          id="reputation-decision-form"
          className="space-y-3"
          onSubmit={(event) => void handleSubmitDecision(event)}
        >
          {decisionState && (
            <p className="text-xs text-text-secondary">
              {ACTION_TYPE_LABEL[decisionState.action.actionType]} ·{" "}
              <span className="font-mono text-text-primary">
                {formatActionTarget(decisionState.action)}
              </span>
            </p>
          )}
          <Textarea
            id="reputation-decision-note"
            label="Ghi chú quyết định"
            required
            maxLength={1000}
            rows={3}
            disabled={decideMut.isPending}
            value={note}
            onChange={(event) => setNote(event.target.value)}
          />
          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
        </form>
      </Modal>
    </div>
  )
}
