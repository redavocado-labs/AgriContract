import { useState } from "react"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"
import { TextInput } from "@/shared/ui/text-input"
import { auditError } from "../api/audit"
import {
  useAdminContractAuditTrail,
  useAdminContractVerification,
} from "../hooks/use-audit"
import { newestFirst } from "../lib/event-labels"
import { AuditChainSummary } from "./audit-chain-summary"
import { AuditRecordList } from "./audit-record-list"

export function AdminContractAuditPanel({
  contractId,
  onChangeContractId,
}: {
  contractId: string
  onChangeContractId: (id: string) => void
}) {
  const [draft, setDraft] = useState(contractId)
  const activeId = contractId.trim()
  const trail = useAdminContractAuditTrail(activeId)
  const verification = useAdminContractVerification(activeId, Boolean(trail.data))

  const effectiveDraft =
    contractId && contractId !== draft && activeId === contractId
      ? contractId
      : draft

  function submit(e: React.FormEvent) {
    e.preventDefault()
    onChangeContractId(effectiveDraft.trim())
  }

  return (
    <div className="space-y-4">
      <form
        onSubmit={submit}
        className="flex flex-col gap-3 rounded-md border border-border bg-surface p-4 sm:flex-row sm:items-end"
      >
        <div className="min-w-0 flex-1">
          <TextInput
            id="admin-audit-contract-id"
            label="Mã hợp đồng (UUID)"
            placeholder="Nhập mã hợp đồng để tra cứu chuỗi bằng chứng"
            value={effectiveDraft}
            onChange={(e) => setDraft(e.target.value)}
          />
        </div>
        <Button type="submit" disabled={!effectiveDraft.trim()}>
          Tra cứu
        </Button>
      </form>

      {!activeId ? (
        <EmptyState
          icon="search"
          title="Chưa chọn hợp đồng"
          description="Nhập mã hợp đồng hoặc bấm vào một hợp đồng từ tab Toàn hệ thống."
        />
      ) : trail.isPending ? (
        <div className="space-y-3">
          <SkeletonCard className="h-28" />
          <SkeletonPanel className="h-48" />
        </div>
      ) : trail.isError ? (
        <EmptyState
          icon="history"
          title={auditError(trail.error)}
          description="Kiểm tra lại mã hợp đồng hoặc thử tải lại sau."
          actionLabel="Thử lại"
          onAction={() => void trail.refetch()}
        />
      ) : (
        trail.data && (
          <>
            <AuditChainSummary
              currentRecordHash={trail.data.currentRecordHash}
              anchorStatus={
                verification.data?.anchorStatus ?? trail.data.anchorStatus
              }
              verification={verification.data}
              verifying={verification.isFetching}
              verifyError={verification.error}
              onVerify={() => void verification.refetch()}
            />
            <AuditRecordList
              records={newestFirst(trail.data.records)}
              mode="admin-contract"
              brokenRecordId={
                verification.data?.status === "BROKEN"
                  ? verification.data.brokenRecordId
                  : null
              }
              indexOffset={trail.data.records.length}
            />
          </>
        )
      )}
    </div>
  )
}
