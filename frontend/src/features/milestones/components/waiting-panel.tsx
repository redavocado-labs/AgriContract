import { useAuthStore } from "@/shared/auth/auth-store"
import type { MilestoneDetail } from "../api/milestones"
import { canReadMilestoneCase } from "../lib/presentation"
import { MilestoneDeltas } from "./delta-rows"
import { EvidenceGallery, Panel, ServerDeadline } from "./milestone-parts"

/** Read-only state for the side that has nothing to do right now. */
export function WaitingPanel({
  title,
  text,
  detail,
  deadline,
}: {
  title: string
  text: string
  detail: MilestoneDetail
  deadline?: { label: string; closesAt: string }
}) {
  const d = detail.sellerDeclaration
  const r = detail.buyerReceipt
  const showEvidence = useAuthStore((state) =>
    canReadMilestoneCase(state.roles)
  )
  return (
    <Panel title={title} description={text}>
      {deadline && (
        <ServerDeadline label={deadline.label} closesAt={deadline.closesAt} />
      )}
      <MilestoneDeltas
        committed={detail.milestone.committedQuantity}
        seller={d?.sellerDeclaredWeight}
        buyer={r?.buyerReceivedWeight}
      />
      {d && showEvidence && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Ảnh cân bên bán</h3>
          <EvidenceGallery
            detail={detail}
            role="SELLER"
            fileIds={[d.sellerEvidenceFileId, d.deliveryCertificateFileId]}
          />
        </div>
      )}
      {r && showEvidence && (
        <div className="space-y-2">
          <h3 className="text-sm font-medium">Ảnh cân bên mua</h3>
          <EvidenceGallery
            detail={detail}
            role="BUYER"
            fileIds={[r.buyerEvidenceFileId, r.deliveryCertificateFileId]}
          />
        </div>
      )}
    </Panel>
  )
}
