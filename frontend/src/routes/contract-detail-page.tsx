import { useParams } from "react-router-dom"

import { ContractPartyAuditTab } from "@/features/audit"
import { ContractDetailView } from "@/features/contracts/components/contract-detail-view"
import { ContractMoneyTab } from "@/features/escrow"
import { ContractEudrPackageTab } from "@/features/eudr"
import { ContractMilestones } from "@/features/milestones/components/contract-milestones"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"

export function ContractDetailPage() {
  const { id = "" } = useParams()
  const userId = useAuthStore((state) => state.userId)

  return (
    <AppPageShell crumbs={[]}>
      <title>Chi tiết hợp đồng — AgriContract</title>
      <ContractDetailView
        key={JSON.stringify([userId, id])}
        id={id}
        renderAuditTab={(contractId, active) => (
          <ContractPartyAuditTab contractId={contractId} active={active} />
        )}
        renderEudrTab={(contractId, active) => (
          <ContractEudrPackageTab contractId={contractId} active={active} />
        )}
        renderMoneyTab={(contractId, active) => (
          <ContractMoneyTab contractId={contractId} active={active} />
        )}
        renderMilestones={(contract) => (
          <ContractMilestones contract={contract} />
        )}
      />
    </AppPageShell>
  )
}
