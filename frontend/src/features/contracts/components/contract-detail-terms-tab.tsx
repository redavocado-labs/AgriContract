import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import type { Contract } from "../types/contract"
import { ContractTerms } from "./contract-terms"

export function ContractDetailTermsTab({ contract }: { contract: Contract }) {
  return (
    <div className="space-y-6">
      {contract.hash ? (
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 rounded-lg border border-border-soft bg-surface-subtle px-4 py-3">
          <p className="text-caption font-semibold text-text-primary">
            Mã vân tay nội dung
          </p>
          <ContentHashDisplay hash={contract.hash} />
        </div>
      ) : (
        <p className="text-meta text-text-secondary">
          Chưa có mã vân tay nội dung.
        </p>
      )}
      <ContractTerms contract={contract} />
    </div>
  )
}
