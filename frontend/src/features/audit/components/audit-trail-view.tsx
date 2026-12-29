import { EmptyState } from "@/shared/ui/empty-state"
import { SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"
import { auditError } from "../api/audit"
import {
  usePartyContractAuditTrail,
  usePartyContractVerification,
} from "../hooks/use-audit"
import { newestFirst } from "../lib/event-labels"
import { AuditChainSummary } from "./audit-chain-summary"
import { AuditRecordList } from "./audit-record-list"

export { AuditChainSummary } from "./audit-chain-summary"
export { AuditRecordDetailModal } from "./audit-record-detail-modal"
export { AuditRecordList } from "./audit-record-list"

export function ContractPartyAuditTab({
  contractId,
  active,
}: {
  contractId: string
  active: boolean
}) {
  const trail = usePartyContractAuditTrail(contractId, active)
  const verification = usePartyContractVerification(contractId, active)

  if (trail.isPending) {
    return (
      <div className="space-y-3">
        <SkeletonCard className="h-28" />
        <SkeletonPanel className="h-48" />
      </div>
    )
  }

  if (trail.isError) {
    return (
      <EmptyState
        icon="history"
        title={auditError(trail.error)}
        description="Bản ghi bằng chứng bắt đầu được tạo từ thời điểm hợp đồng được ký."
      />
    )
  }

  if (!trail.data) return null
  const ordered = newestFirst(trail.data.records)

  return (
    <div className="space-y-4">
      <AuditChainSummary
        currentRecordHash={trail.data.currentRecordHash}
        anchorStatus={verification.data?.anchorStatus ?? trail.data.anchorStatus}
        verification={verification.data}
        verifying={verification.isFetching}
        verifyError={verification.error}
        onVerify={() => void verification.refetch()}
      />
      <AuditRecordList
        records={ordered}
        mode="party"
        brokenRecordId={
          verification.data?.status === "BROKEN"
            ? verification.data.brokenRecordId
            : null
        }
        indexOffset={trail.data.records.length}
      />
    </div>
  )
}
