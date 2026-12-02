import { useEffect, useRef, useState, type ReactNode } from "react"
import { useSearchParams } from "react-router-dom"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { TwoColumn } from "@/shared/layout"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { KeyValueList } from "@/shared/ui/key-value-list"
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
        <TwoColumn
          aside={
            <div className="space-y-4">
              <KeyValueList
                items={[
                  {
                    label: "Số đợt giao",
                    value: `${milestoneCount} đợt`,
                  },
                  {
                    label: "Tổng khối lượng",
                    value:
                      totalQuantity > 0
                        ? `${new Intl.NumberFormat("vi-VN").format(totalQuantity)} kg`
                        : "—",
                  },
                  {
                    label: "Đơn giá",
                    value: unitPrice
                      ? `${formatDecimalVnd(unitPrice)} ₫/kg`
                      : "—",
                  },
                  {
                    label: "Tổng giá trị",
                    value:
                      totalValue > 0
                        ? `${formatDecimalVnd(String(totalValue))} ₫`
                        : "—",
                    tone: "primary",
                  },
                  {
                    label: "Mã vân tay",
                    value: contract.hash ? contract.hash.slice(0, 12) : "Chưa có",
                  },
                  ...((contract.status === "OFFERED" ||
                    contract.status === "NEGOTIATING") &&
                  contract.offerExpiresAt
                    ? [
                        {
                          label: "Hạn hiệu lực đề nghị",
                          value: vietnamTime(contract.offerExpiresAt),
                        },
                      ]
                    : []),
                ]}
              />
              <Button
                type="button"
                variant="outline"
                className="w-full"
                onClick={() => changeTab("terms")}
              >
                <span>Xem toàn bộ điều khoản</span>
              </Button>
            </div>
          }
        >
          <div className="space-y-5">
            {changed ? (
              <Banner variant="warning">
                Điều khoản vừa thay đổi. Hãy đọc lại nội dung và mã vân tay mới;
                bản đề xuất và xác nhận cũ đã được bỏ.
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

            {renderMilestones(contract)}
            <ActivationRecoveryPanel contract={contract} />
          </div>
        </TwoColumn>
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
        <TwoColumn
          stickyAside
          aside={
            <div className="space-y-4">
              <div className="space-y-2">
                <h3 className="text-h3 font-bold text-text-primary">
                  Tóm tắt điều khoản sắp ký
                </h3>
                <KeyValueList
                  items={[
                    {
                      label: "Số đợt giao",
                      value: `${contract.milestones.length} đợt`,
                    },
                    {
                      label: "Tổng khối lượng",
                      value:
                        totalQuantity > 0
                          ? `${new Intl.NumberFormat("vi-VN").format(totalQuantity)} kg`
                          : "—",
                    },
                    {
                      label: "Đơn giá chốt",
                      value: unitPrice
                        ? `${formatDecimalVnd(unitPrice)} ₫/kg`
                        : "—",
                      tone: "primary",
                    },
                    {
                      label: "Tổng giá trị",
                      value:
                        totalValue > 0
                          ? `${formatDecimalVnd(String(totalValue))} ₫`
                          : "—",
                      tone: "primary",
                    },
                  ]}
                />
              </div>
              <Button
                type="button"
                variant="outline"
                className="w-full"
                onClick={() => changeTab("terms")}
              >
                <span>Xem toàn bộ điều khoản</span>
              </Button>
            </div>
          }
        >
          <div id="signing-panel" className="space-y-6">
            {actions.canNegotiate ? (
              <Banner variant="warning">
                CHƯA CÓ HIỆU LỰC — thông tin điều khoản dưới đây không phải PDF
                hợp đồng do máy chủ phát hành.
              </Banner>
            ) : null}
            <NegotiationForm
              key={`terms-${contract.hash}`}
              contract={contract}
            />
            <SigningPanel
              key={`sign-${contract.hash}`}
              contract={contract}
            />
          </div>
        </TwoColumn>
      ) : null}

      {activeTab === "lifecycle" && showLifecycleTab ? (
        <div className="space-y-6">
          <TerminationPanel contract={contract} />
          <ReplacementPanel contract={contract} />
        </div>
      ) : null}

      {activeTab === "evidence" && showEvidenceTab ? (
        <div className="space-y-6">
          {renderAuditTab(contract.id, true)}
          <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
            <h2 className="text-h2 font-bold text-text-primary">
              Tài liệu hợp đồng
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
      ) : null}
      {activeTab === "eudr" && showEvidenceTab && renderEudrTab ? (
        <div className="space-y-6">{renderEudrTab(contract.id, true)}</div>
      ) : null}
    </div>
  )
}
