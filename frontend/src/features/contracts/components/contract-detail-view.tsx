import { useEffect, useRef, useState, type ReactNode } from "react"
import { useSearchParams } from "react-router-dom"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Button } from "@/shared/ui/button"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { useToast } from "@/shared/ui/toast"
import { useContract } from "../hooks/use-contracts"
import { getContractAvailableActions } from "../lib/available-actions"
import {
  computeContractSummaryMetrics,
  hasLifecycleTabContent,
} from "../lib/contract-detail-metrics"
import type { Contract } from "../types/contract"
import { ContractDetailEvidenceTab } from "./contract-detail-evidence-tab"
import { ContractDetailOverviewTab } from "./contract-detail-overview-tab"
import { ContractDetailSignTab } from "./contract-detail-sign-tab"
import { ContractDetailTermsTab } from "./contract-detail-terms-tab"
import { ContractBadge, ContractFailure, ContractLoading } from "./contract-state"
import { ReplacementPanel } from "./replacement-panel"
import { TerminationPanel } from "./termination-panel"
import { WithdrawOffer } from "./withdraw-offer"

type DetailTab =
  | "overview"
  | "terms"
  | "money"
  | "sign"
  | "lifecycle"
  | "evidence"
  | "eudr"

function resolveInitialTab(raw: string | null): DetailTab {
  if (
    raw === "terms" ||
    raw === "money" ||
    raw === "sign" ||
    raw === "lifecycle" ||
    raw === "evidence" ||
    raw === "eudr"
  ) {
    return raw
  }
  return "overview"
}

export function ContractDetailView({
  id,
  renderAuditTab,
  renderEudrTab,
  renderMoneyTab,
  renderMilestones,
}: {
  id: string
  renderAuditTab: (contractId: string, active: boolean) => ReactNode
  renderEudrTab?: (contractId: string, active: boolean) => ReactNode
  renderMoneyTab?: (contractId: string, active: boolean) => ReactNode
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
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const [tab, setTab] = useState<DetailTab>(() =>
    resolveInitialTab(searchParams.get("tab"))
  )
  const toast = useToast()

  function changeTab(next: string) {
    const resolved = resolveInitialTab(next)
    setTab(resolved)
    setSearchParams(
      (prev) => {
        const copy = new URLSearchParams(prev)
        if (resolved === "overview") copy.delete("tab")
        else copy.set("tab", resolved)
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
  const showSignTab = contract.generation === "coffee" && actions.canSign
  const showLifecycleTab = hasLifecycleTabContent(contract)

  const tabs: Array<{ key: DetailTab; label: string }> = [
    { key: "overview", label: "Tổng quan" },
    { key: "terms", label: "Điều khoản" },
    ...(isParty && renderMoneyTab
      ? [{ key: "money" as const, label: "Tiền" }]
      : []),
    ...(showSignTab ? [{ key: "sign" as const, label: "Đàm phán & ký" }] : []),
    ...(showLifecycleTab
      ? [{ key: "lifecycle" as const, label: "Chấm dứt & thay thế" }]
      : []),
    ...(isParty
      ? [{ key: "evidence" as const, label: "Tài liệu & bằng chứng" }]
      : []),
    ...(isParty && renderEudrTab
      ? [{ key: "eudr" as const, label: "Gói EUDR" }]
      : []),
  ]

  const activeTab: DetailTab = tabs.some((item) => item.key === tab)
    ? tab
    : "overview"

  const { milestoneCount, totalQuantity, totalValue, unitPrice } =
    computeContractSummaryMetrics(contract)

  return (
    <div className="space-y-6">
      <PageHeader
        crumbs={[
          { label: "Hợp đồng", to: "/contracts" },
          { label: contract.id.slice(0, 8), mono: true },
        ]}
        badges={[<ContractBadge key="status" status={contract.status} />]}
        title={contract.productName ?? "Chi tiết hợp đồng"}
        subtitle={
          <span className="inline-flex flex-wrap items-baseline gap-x-5 gap-y-1 text-meta">
            <span>
              <span className="text-text-muted">Bên mua </span>
              <span className="font-semibold text-text-primary">
                {contract.buyerName ?? contract.buyerId.slice(0, 8)}
              </span>
            </span>
            <span>
              <span className="text-text-muted">Bên bán </span>
              <span className="font-semibold text-text-primary">
                {contract.sellerName ?? contract.sellerId.slice(0, 8)}
              </span>
            </span>
            <span title={contract.id}>
              <span className="text-text-muted">Mã hợp đồng </span>
              <span className="tabular-nums">{contract.id.slice(0, 8)}</span>
            </span>
          </span>
        }
        action={
          <div className="flex flex-col gap-3 sm:flex-row [&>button]:w-full sm:[&>button]:w-auto">
            {actions.nextStep?.cta !== "Tải lại trạng thái" ? (
              <Button
                variant="outline"
                disabled={query.isFetching}
                onClick={() => void query.refetch()}
              >
                <span>Tải lại trạng thái</span>
              </Button>
            ) : null}
            {actions.canWithdraw ? <WithdrawOffer contract={contract} /> : null}
          </div>
        }
      />

      {actions.nextStep && activeTab !== "sign" ? (
        <NextStep
          tone={actions.nextStep.tone}
          heading={actions.nextStep.heading}
          detail={actions.nextStep.detail}
          cta={actions.nextStep.cta}
          onAction={() => {
            if (showSignTab) changeTab("sign")
            else void query.refetch()
          }}
        />
      ) : null}

      <TabsUnderline
        tabs={tabs}
        value={activeTab}
        onChange={changeTab}
        scrollable
      />

      <div key={activeTab} className="animate-page-in">
        {activeTab === "overview" ? (
          <ContractDetailOverviewTab
            contract={contract}
            milestoneCount={milestoneCount}
            totalQuantity={totalQuantity}
            unitPrice={unitPrice}
            totalValue={totalValue}
            changed={changed}
            activationCheck={query.activationCheck}
            renderMilestones={renderMilestones}
          />
        ) : null}

        {activeTab === "terms" ? (
          <ContractDetailTermsTab contract={contract} />
        ) : null}

        {activeTab === "money" && isParty && renderMoneyTab ? (
          <div className="space-y-6">{renderMoneyTab(contract.id, true)}</div>
        ) : null}

        {activeTab === "sign" && showSignTab ? (
          <ContractDetailSignTab
            contract={contract}
            milestoneCount={milestoneCount}
            totalQuantity={totalQuantity}
            unitPrice={unitPrice}
            totalValue={totalValue}
            canNegotiate={actions.canNegotiate}
            onViewTerms={() => changeTab("terms")}
          />
        ) : null}

        {activeTab === "lifecycle" && showLifecycleTab ? (
          <div className="space-y-6">
            <TerminationPanel contract={contract} />
            <ReplacementPanel contract={contract} />
          </div>
        ) : null}

        {activeTab === "evidence" && isParty ? (
          <ContractDetailEvidenceTab
            contractId={contract.id}
            renderAuditTab={renderAuditTab}
          />
        ) : null}
        {activeTab === "eudr" && isParty && renderEudrTab ? (
          <div className="space-y-6">{renderEudrTab(contract.id, true)}</div>
        ) : null}
      </div>
    </div>
  )
}
