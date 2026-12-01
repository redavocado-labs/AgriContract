import { useEffect, useRef, useState, type ReactNode } from "react"
import { useSearchParams } from "react-router-dom"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { useToast } from "@/shared/ui/toast"
import { capabilities } from "../api/capabilities"
import { useContract } from "../hooks/use-contracts"
import { getContractAvailableActions } from "../lib/available-actions"
import type { Contract } from "../types/contract"
import { activationMessage } from "../types/presentation"
import { ActivationRecoveryPanel } from "./activation-recovery-panel"
import { ContractBadge, ContractFailure, ContractLoading } from "./contract-state"
import { ContractTerms } from "./contract-terms"
import { NegotiationForm } from "./negotiation-form"
import { RemedyDecisionDetails } from "./remedy-decision"
import { ReplacementPanel } from "./replacement-panel"
import { SigningPanel } from "./signing-panel"
import { TerminationPanel } from "./termination-panel"
import { WithdrawOffer } from "./withdraw-offer"

export function ContractDetailView({
  id,
  renderAuditTab,
  renderMilestones,
}: {
  id: string
  renderAuditTab: (contractId: string, active: boolean) => ReactNode
  renderMilestones: (contract: Contract) => ReactNode
}) {
  const query = useContract(id)
  const contract = query.data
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
    setSearchParams(
      (prev) => {
        const copy = new URLSearchParams(prev)
        if (resolved === "evidence") copy.set("tab", "evidence")
        else copy.delete("tab")
        return copy
      },
      { replace: true }
    )
  }

  useEffect(() => {
    if (!contract) return
    if (previous.current?.hash && previous.current.hash !== contract.hash)
      setChanged(true)
    if (previous.current?.status === "SIGNED" && contract.status === "ACTIVE")
      toast.add({ title: "Hợp đồng đã có hiệu lực", type: "success" })
    previous.current = { hash: contract.hash, status: contract.status }
  }, [contract, toast])

  if (query.isPending) return <ContractLoading />
  if (showReadFailure) {
    return (
      <ContractFailure
        error={query.error}
        retry={() => void query.refetch()}
      />
    )
  }
  if (!contract) return null

  const actions = getContractAvailableActions(contract, roles)

  return (
    <div className="space-y-6">
      <PageHeader
        crumbs={[
          { label: "Hợp đồng", to: "/contracts" },
          { label: contract.id.slice(0, 8), mono: true },
        ]}
        badges={[<ContractBadge key="status" status={contract.status} />]}
        title="Chi tiết hợp đồng"
        subtitle={<span className="font-mono text-caption">{contract.id}</span>}
        action={
          <div className="flex flex-wrap gap-3">
            <Button
              variant="outline"
              disabled={query.isFetching}
              onClick={() => void query.refetch()}
            >
              <span>Tải lại trạng thái</span>
            </Button>
            {actions.canWithdraw ? <WithdrawOffer contract={contract} /> : null}
          </div>
        }
      />

      {actions.nextStep ? (
        <NextStep
          tone={actions.nextStep.tone}
          heading={actions.nextStep.heading}
          detail={actions.nextStep.detail}
          cta={actions.nextStep.cta}
          onAction={() => void query.refetch()}
        />
      ) : null}

      {showEvidenceTab ? (
        <TabsUnderline
          tabs={[
            { key: "overview", label: "Tổng quan hợp đồng" },
            { key: "evidence", label: "Bằng chứng" },
          ]}
          value={tab}
          onChange={changeTab}
          scrollable
        />
      ) : null}

      {showEvidenceTab && tab === "evidence" ? (
        renderAuditTab(contract.id, true)
      ) : (
        <div className="space-y-6">
          {changed ? (
            <Banner variant="warning">
              Điều khoản vừa thay đổi. Hãy đọc lại nội dung và mã vân tay mới;
              bản đề xuất và xác nhận cũ đã được bỏ.
            </Banner>
          ) : null}

          {actions.canNegotiate ? (
            <Banner variant="warning">
              CHƯA CÓ HIỆU LỰC — thông tin điều khoản dưới đây không phải PDF
              hợp đồng do máy chủ phát hành.
            </Banner>
          ) : null}

          {contract.terminalDecision ? (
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
                  : "Đang chờ trả cọc/tiền về"}
              </Banner>
              <RemedyDecisionDetails
                decision={contract.terminalDecision.remedyDecision}
                title="Quyết định tiền cuối hợp đồng"
              />
            </>
          ) : (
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
          )}

          {query.activationCheck === "pending" ? (
            <p role="status" className="text-caption text-text-secondary">
              Tự kiểm tra trạng thái mỗi 5 giây, tối đa 2 phút.
            </p>
          ) : null}

          {query.activationCheck === "timed-out" ||
          query.activationCheck === "interrupted" ? (
            <Banner variant="warning" role="status">
              {query.activationCheck === "timed-out"
                ? "Đã hết thời gian kiểm tra tự động."
                : "Không tải được trạng thái mới từ máy chủ."}{" "}
              Chưa có xác nhận kích hoạt. Dùng “Tải lại trạng thái” để kiểm tra.
            </Banner>
          ) : null}

          {contract.generation === "legacy" ? (
            <Banner variant="info">
              Hợp đồng theo định dạng cũ — chỉ xem thông tin, không đàm phán
              hoặc ký theo quy trình mới.
            </Banner>
          ) : null}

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

          {renderMilestones(contract)}
          <ActivationRecoveryPanel contract={contract} />
          <TerminationPanel contract={contract} />
          <ReplacementPanel contract={contract} />
          <ContractTerms contract={contract} />

          {contract.generation === "coffee" && actions.canSign ? (
            <div id="signing-panel" className="space-y-6">
              <NegotiationForm
                key={`terms-${contract.hash}`}
                contract={contract}
              />
              <SigningPanel
                key={`sign-${contract.hash}`}
                contract={contract}
              />
            </div>
          ) : null}

          <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
            <h2 className="text-h2 font-bold text-text-primary">
              Tài liệu &amp; lịch sử
            </h2>
            {!capabilities.documents.enabled ? (
              <Banner variant="info">{capabilities.documents.reason}</Banner>
            ) : null}
            <div className="flex flex-wrap gap-3">
              <Button
                disabled={!capabilities.documents.enabled}
                variant="outline"
              >
                <span>Xem PDF nháp</span>
              </Button>
              <Button
                disabled={!capabilities.documents.enabled}
                variant="outline"
              >
                <span>Tải PDF đã ký</span>
              </Button>
            </div>
          </section>
        </div>
      )}
    </div>
  )
}
