import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import type { Contract } from "../types/contract"
import { ContractTerms } from "./contract-terms"

export function ContractDetailTermsTab({ contract }: { contract: Contract }) {
  return (
    <div className="space-y-6">
      {contract.hash ? (
        <div className="rounded-lg border border-border bg-surface p-5">
          <p className="mb-2 text-meta font-semibold text-text-primary">
            Mã vân tay nội dung từ máy chủ
          </p>
          <ContentHashDisplay hash={contract.hash} />
          <p className="mt-2 text-caption text-text-secondary">
            {`Mẫu hợp đồng ${String(contract.terms.contractTemplateCode ?? "VN_COFFEE_B2B")} phiên bản ${String(contract.terms.contractTemplateVersion ?? "chưa xác định")}. Mã vân tay đổi mỗi lần điều khoản được sửa.`}
          </p>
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
