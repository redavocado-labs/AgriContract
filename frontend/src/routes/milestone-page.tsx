import { useParams } from "react-router-dom"

import { MilestoneDetailView } from "@/features/milestones/components/milestone-detail-view"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"

export function MilestonePage() {
  const { id = "", milestoneId = "" } = useParams()
  const userId = useAuthStore((state) => state.userId)

  return (
    <AppPageShell crumbs={[]}>
      <title>Đợt giao hàng — AgriContract</title>
      <MilestoneDetailView
        key={JSON.stringify([userId, id, milestoneId])}
        contractId={id}
        milestoneId={milestoneId}
      />
    </AppPageShell>
  )
}
