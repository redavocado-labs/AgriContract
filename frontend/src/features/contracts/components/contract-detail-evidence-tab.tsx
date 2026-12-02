import type { ReactNode } from "react"

import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { capabilities } from "../api/capabilities"

export function ContractDetailEvidenceTab({
  contractId,
  renderAuditTab,
}: {
  contractId: string
  renderAuditTab: (contractId: string, active: boolean) => ReactNode
}) {
  return (
    <div className="space-y-6">
      {renderAuditTab(contractId, true)}
      <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
        <h2 className="text-h2 font-bold text-text-primary">
          Tài liệu hợp đồng
        </h2>
        {!capabilities.documents.enabled ? (
          <Banner variant="info">{capabilities.documents.reason}</Banner>
        ) : null}
        <div className="flex flex-wrap gap-3">
          <Button disabled={!capabilities.documents.enabled} variant="outline">
            <span>Xem PDF nháp</span>
          </Button>
          <Button disabled={!capabilities.documents.enabled} variant="outline">
            <span>Tải PDF đã ký</span>
          </Button>
        </div>
      </section>
    </div>
  )
}
