import { useEffect, useRef, useState } from "react"
import { Link, useParams, useSearchParams } from "react-router-dom"
import { useContract } from "@/features/contracts/hooks/use-contracts"
import { ContractPartyAuditTab } from "@/features/audit"
import { ContractsLayout } from "@/features/contracts/components/contracts-layout"
import {
  ContractBadge,
  ContractFailure,
  ContractLoading,
} from "@/features/contracts/components/contract-state"
import { RemedyDecisionDetails } from "@/features/contracts/components/remedy-decision"
import { ReplacementPanel } from "@/features/contracts/components/replacement-panel"
import { TerminationPanel } from "@/features/contracts/components/termination-panel"
import { ContractTerms } from "@/features/contracts/components/contract-terms"
import { ActivationRecoveryPanel } from "@/features/contracts/components/activation-recovery-panel"
import { SigningPanel } from "@/features/contracts/components/signing-panel"
import { NegotiationForm } from "@/features/contracts/components/negotiation-form"
import { activationMessage } from "@/features/contracts/types/presentation"
import { capabilities } from "@/features/contracts/api/capabilities"
import { WithdrawOffer } from "@/features/contracts/components/withdraw-offer"
import { ContractMilestones } from "@/features/milestones/components/contract-milestones"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { useToast } from "@/shared/ui/toast"

export function ContractDetailPage() {
  const { id = "" } = useParams()
  const userId = useAuthStore((state) => state.userId)
  return <Detail key={JSON.stringify([userId, id])} id={id} />
}
function Detail({ id }: { id: string }) {
  const query = useContract(id)
  const contract = query.data
  const replacedContract = useContract(contract?.replacesContractId ?? "")
  const replacementConfirmed =
    !contract?.replacesContractId ||
    (replacedContract.data?.replacementProposal?.replacementContractId ===
      contract.id &&
      replacedContract.data.replacementProposal.confirmedAt != null &&
      Date.parse(replacedContract.data.replacementProposal.expiresAt) >
        Date.now())
  const readStatus = parseApiError(query.error).status
  const showReadFailure =
    query.isError &&
    (contract?.status !== "SIGNED" || [401, 403, 404].includes(readStatus))
  const previous = useRef<{ hash: string | null; status: string } | null>(null)
  const [changed, setChanged] = useState(false)
  const [searchParams, setSearchParams] = useSearchParams()
  const roles = useAuthStore((state) => state.roles)
  const showEvidenceTab =
    roles.includes("BUYER") || roles.includes("SELLER")
  const [tab, setTab] = useState<"overview" | "evidence">(
    showEvidenceTab && searchParams.get("tab") === "evidence"
      ? "evidence"
      : "overview"
  )
  const toast = useToast()

  function changeTab(next: string) {
    const resolved = next === "evidence" ? "evidence" : "overview"
    setTab(resolved)
    setSearchParams((prev) => {
      const copy = new URLSearchParams(prev)
      if (resolved === "evidence") copy.set("tab", "evidence")
      else copy.delete("tab")
      return copy
    }, { replace: true })
  }
  useEffect(() => {
    if (!contract) return
    if (previous.current?.hash && previous.current.hash !== contract.hash)
      setChanged(true)
    if (previous.current?.status === "SIGNED" && contract.status === "ACTIVE")
      toast.add({ title: "Hợp đồng đã có hiệu lực", type: "success" })
    previous.current = { hash: contract.hash, status: contract.status }
  }, [contract, toast])
  return (
    <ContractsLayout title="Chi tiết hợp đồng">
      {query.isPending ? (
        <ContractLoading />
      ) : showReadFailure ? (
        <ContractFailure
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : (
        contract && (
          <>
            <div className="flex flex-wrap items-center gap-3">
              <span className="break-all font-mono text-sm">{contract.id}</span>
              <ContractBadge status={contract.status} />
              <div className="flex flex-wrap gap-3 sm:ml-auto">
                <Button
                  variant="outline"
                  disabled={query.isFetching}
                  onClick={() => void query.refetch()}
                >
                  Tải lại trạng thái
                </Button>
                <WithdrawOffer contract={contract} />
              </div>
            </div>
            {showEvidenceTab && (
              <TabsUnderline
                tabs={[
                  { key: "overview", label: "Tổng quan hợp đồng" },
                  { key: "evidence", label: "Bằng chứng" },
                ]}
                value={tab}
                onChange={changeTab}
                scrollable
              />
            )}
            {showEvidenceTab && tab === "evidence" ? (
              <ContractPartyAuditTab
                contractId={contract.id}
                active={tab === "evidence"}
              />
            ) : (
              <>
                {changed && (
              <Banner variant="warning">
                Điều khoản vừa thay đổi. Hãy đọc lại nội dung và mã vân tay mới;
                bản đề xuất và xác nhận cũ đã được bỏ.
              </Banner>
            )}
            {["OFFERED", "NEGOTIATING"].includes(contract.status) && (
              <Banner variant="warning">
                CHƯA CÓ HIỆU LỰC — thông tin điều khoản dưới đây không phải PDF
                hợp đồng do máy chủ phát hành.
              </Banner>
            )}
            {contract.replacesContractId && (
              <Banner variant="info">
                <Link
                  to={`/contracts/${encodeURIComponent(contract.replacesContractId)}`}
                  className="font-medium underline"
                >
                  Thay thế hợp đồng #{contract.replacesContractId.slice(0, 8)}
                </Link>
              </Banner>
            )}
            {["REPLACEMENT_PENDING", "SUPERSEDE_REFUND_PENDING", "SUPERSEDED"].includes(
              contract.status
            ) && (
              <Banner
                variant={contract.status === "SUPERSEDED" ? "info" : "warning"}
              >
                {contract.status === "REPLACEMENT_PENDING"
                  ? "Đang thay thế — hợp đồng mới đã đủ hai chữ ký; mọi thao tác trên hợp đồng cũ đã khoá."
                  : contract.status === "SUPERSEDE_REFUND_PENDING"
                    ? "Đang hoàn tiền để thay thế — chờ hoàn tiền về trước khi kích hoạt hợp đồng mới."
                    : "Đã được thay thế — hợp đồng này chỉ để xem, mọi thao tác đã khoá."}{" "}
                {contract.supersededByContractId && (
                  <Link
                    to={`/contracts/${encodeURIComponent(contract.supersededByContractId)}`}
                    className="font-medium underline"
                  >
                    Xem hợp đồng thay thế #{contract.supersededByContractId.slice(0, 8)}
                  </Link>
                )}
              </Banner>
            )}
            {contract.terminalDecision?.targetStatus === "SUPERSEDED" ? (
              // D128: the replacement banner above already says where the old contract stands.
              <RemedyDecisionDetails
                decision={contract.terminalDecision.remedyDecision}
                title="Quyết định hoàn tiền để thay thế hợp đồng"
              />
            ) : contract.terminalDecision ? (
              <>
                <Banner
                  variant={
                    contract.terminalDecision.moneyCleared ? "success" : "info"
                  }
                >
                  {contract.terminalDecision.moneyCleared
                    ? contract.terminalDecision.targetStatus === "SETTLED"
                      ? "Đã hoàn tất"
                      : "Đã chấm dứt hợp đồng"
                    : contract.terminalDecision.targetStatus === "TERMINATED"
                      ? "Đang chấm dứt hợp đồng — chờ hoàn cọc/tiền về (mọi thao tác giao hàng đã khoá)"
                      : "Đang chờ trả cọc/tiền về"}
                </Banner>
                <RemedyDecisionDetails
                  decision={contract.terminalDecision.remedyDecision}
                  title="Quyết định tiền cuối hợp đồng"
                />
              </>
            ) : contract.replacesContractId && contract.status === "SIGNED" ? (
              <Banner variant="info">
                Chờ hoàn tiền hợp đồng cũ — hợp đồng mới đã đủ hai chữ ký và sẽ
                chuyển sang hiệu lực sau khi hợp đồng cũ hoàn tiền xong.
              </Banner>
            ) : ![
                "REPLACEMENT_PENDING",
                "SUPERSEDE_REFUND_PENDING",
                "SUPERSEDED",
              ].includes(contract.status) ? (
              <Banner
                variant={
                  contract.status === "ACTIVE" || contract.status === "SETTLED"
                    ? "success"
                    : "info"
                }
              >
                {contract.status === "SETTLED"
                  ? "Đã hoàn tất"
                  : activationMessage(contract.status)}
              </Banner>
            ) : null}
            {query.activationCheck === "pending" && (
              <p role="status" className="text-xs text-text-secondary">
                Tự kiểm tra trạng thái mỗi 5 giây, tối đa 2 phút.
              </p>
            )}
            {(query.activationCheck === "timed-out" ||
              query.activationCheck === "interrupted") && (
              <Banner variant="warning" role="status">
                {query.activationCheck === "timed-out"
                  ? "Đã hết thời gian kiểm tra tự động."
                  : "Không tải được trạng thái mới từ máy chủ."}{" "}
                Chưa có xác nhận kích hoạt. Dùng “Tải lại trạng thái” để kiểm tra.
              </Banner>
            )}
            {contract.generation === "legacy" && (
              <Banner variant="info">
                Hợp đồng theo định dạng cũ — chỉ xem thông tin, không đàm phán
                hoặc ký theo quy trình mới.
              </Banner>
            )}
            {contract.hash ? (
              <div className="rounded-md border border-border bg-surface p-4">
                <p className="mb-2 text-sm">Mã vân tay nội dung từ máy chủ</p>
                <ContentHashDisplay hash={contract.hash} />
                <p className="mt-2 text-xs text-text-secondary">
                  Mẫu hợp đồng{" "}
                  {String(
                    contract.terms.contractTemplateCode ?? "VN_COFFEE_B2B"
                  )}{" "}
                  phiên bản{" "}
                  {String(
                    contract.terms.contractTemplateVersion ?? "chưa xác định"
                  )}
                  . Mã vân tay đổi mỗi lần điều khoản được sửa.
                </p>
              </div>
            ) : (
              <p className="text-sm text-text-secondary">
                Chưa có mã vân tay nội dung.
              </p>
            )}
            <TerminationPanel contract={contract} />
            <ReplacementPanel contract={contract} />
            <ContractMilestones contract={contract} />
            <ActivationRecoveryPanel
              key={`activation-${contract.hash}-${contract.status}`}
              contract={contract}
            />
            <ContractTerms contract={contract} />
            {contract.generation === "coffee" &&
              ["OFFERED", "NEGOTIATING"].includes(contract.status) && (
                <>
                  {!contract.replacesContractId && (
                    <NegotiationForm
                      key={`terms-${contract.hash}`}
                      contract={contract}
                    />
                  )}
                  <SigningPanel
                    key={`sign-${contract.hash}-${replacementConfirmed}`}
                    contract={contract}
                    replacementConfirmed={replacementConfirmed}
                  />
                </>
              )}
            <section className="space-y-3 rounded-md border border-border bg-surface p-4">
              <h2 className="text-lg">Tài liệu & lịch sử</h2>
              {!capabilities.documents.enabled && (
                <Banner variant="info">{capabilities.documents.reason}</Banner>
              )}
              <div className="flex flex-wrap gap-3">
                <Button
                  disabled={!capabilities.documents.enabled}
                  variant="outline"
                >
                  Xem PDF nháp
                </Button>
                <Button
                  disabled={!capabilities.documents.enabled}
                  variant="outline"
                >
                  Tải PDF đã ký
                </Button>
              </div>
            </section>
              </>
            )}
          </>
        )
      )}
    </ContractsLayout>
  )
}
