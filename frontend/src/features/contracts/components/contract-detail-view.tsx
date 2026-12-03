import { useEffect, useRef, useState, type ReactNode } from "react"
import { useSearchParams } from "react-router-dom"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { NextStep } from "@/shared/ui/next-step"
import { PageHeader } from "@/shared/ui/page-header"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { useToast } from "@/shared/ui/toast"
import { useContract } from "../hooks/use-contracts"
import { getContractAvailableActions } from "../lib/available-actions"
import type { Contract } from "../types/contract"
import { ContractDetailEvidenceTab } from "./contract-detail-evidence-tab"
import { ContractDetailOverviewTab } from "./contract-detail-overview-tab"
import { ContractDetailSignTab } from "./contract-detail-sign-tab"
import { ContractBadge, ContractFailure, ContractLoading } from "./contract-state"
import { ContractTerms } from "./contract-terms"
import { ReplacementPanel } from "./replacement-panel"
import { TerminationPanel } from "./termination-panel"
import { WithdrawOffer } from "./withdraw-offer"

type DetailTab = "overview" | "terms" | "sign" | "lifecycle" | "evidence" | "eudr"

function resolveInitialTab(raw: string | null): DetailTab {
  if (
    raw === "terms" ||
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
  renderMilestones,
}: {
  id: string
  renderAuditTab: (contractId: string, active: boolean) => ReactNode
  renderEudrTab?: (contractId: string, active: boolean) => ReactNode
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
  const showEvidenceTab = roles.includes("BUYER") || roles.includes("SELLER")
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
  const showLifecycleTab =
    contract.status === "ACTIVE" ||
    contract.status === "REPLACEMENT_PENDING" ||
    contract.status === "SUPERSEDE_REFUND_PENDING" ||
    contract.status === "TERMINATED" ||
    contract.status === "SUPERSEDED" ||
    Boolean(contract.mutualTerminationProposal) ||
    Boolean(contract.replacementProposal) ||
    (contract.terminationRights?.length ?? 0) > 0

  const tabs: Array<{ key: DetailTab; label: string }> = [
    { key: "overview", label: "Tổng quan" },
    { key: "terms", label: "Điều khoản" },
    ...(showSignTab ? [{ key: "sign" as const, label: "Đàm phán & ký" }] : []),
    ...(showLifecycleTab
      ? [{ key: "lifecycle" as const, label: "Chấm dứt & thay thế" }]
      : []),
    ...(showEvidenceTab
      ? [{ key: "evidence" as const, label: "Tài liệu & bằng chứng" }]
      : []),
    ...(showEvidenceTab && renderEudrTab
      ? [{ key: "eudr" as const, label: "Gói EUDR" }]
      : []),
  ]

  const activeTab: DetailTab = tabs.some((item) => item.key === tab)
    ? tab
    : "overview"

  const schedule = Array.isArray(contract.terms.milestoneSchedule)
    ? contract.terms.milestoneSchedule
    : []
  const milestoneCount = contract.milestones.length || schedule.length

  const totalQuantity =
    contract.milestones.length > 0
      ? contract.milestones.reduce((sum, item) => sum + item.committedQuantity, 0)
      : schedule.length > 0
        ? schedule.reduce((sum, raw) => {
            const qty =
              raw && typeof raw === "object"
                ? Number((raw as Record<string, unknown>).committedQuantity)
                : 0
            return Number.isFinite(qty) ? sum + qty : sum
          }, 0)
        : Number(contract.reservedQuantity ?? 0) || 0

  const rawTotalValue =
    contract.milestones.length > 0
      ? contract.milestones.reduce((sum, item) => {
          const amount = Number(item.batchAmount)
          return Number.isFinite(amount) ? sum + amount : sum
        }, 0)
      : Number(contract.terms.totalContractValue ?? 0)
  const totalValue = Number.isFinite(rawTotalValue) ? rawTotalValue : 0

  const unitPrice =
    contract.milestones[0]?.effectiveUnitPrice ??
    (typeof contract.terms.agreedPrice === "string" ||
    typeof contract.terms.agreedPrice === "number"
      ? String(contract.terms.agreedPrice)
      : typeof contract.terms.unitPrice === "string" ||
          typeof contract.terms.unitPrice === "number"
        ? String(contract.terms.unitPrice)
        : null)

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

      {activeTab === "overview" ? (
        <ContractDetailOverviewTab
          contract={contract}
          milestoneCount={milestoneCount}
          totalQuantity={totalQuantity}
          unitPrice={unitPrice}
          totalValue={totalValue}
          changed={changed}
          activationCheck={query.activationCheck}
          onViewTerms={() => changeTab("terms")}
          renderMilestones={renderMilestones}
        />
      ) : null}

      {activeTab === "terms" ? (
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

      {activeTab === "evidence" && showEvidenceTab ? (
        <ContractDetailEvidenceTab
          contractId={contract.id}
          renderAuditTab={renderAuditTab}
        />
      ) : null}
      {activeTab === "eudr" && showEvidenceTab && renderEudrTab ? (
        <div className="space-y-6">{renderEudrTab(contract.id, true)}</div>
      ) : null}
    </div>
  )
}
