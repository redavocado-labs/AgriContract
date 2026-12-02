import { useState } from "react"
import { useNavigate } from "react-router-dom"

import { ContractExportsActions } from "@/features/contracts/components/contract-exports-actions"
import {
  ContractBadge,
  ContractFailure,
  ContractLoading,
} from "@/features/contracts/components/contract-state"
import { useContracts } from "@/features/contracts/hooks/use-contracts"
import type {
  Contract,
  ParticipantRole,
} from "@/features/contracts/types/contract"
import {
  decimalMoney,
  filterStatusOptions,
} from "@/features/contracts/types/presentation"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { ActionRow } from "@/shared/ui/action-row"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"

export function ContractsPage() {
  const { roles } = useAuthStore()
  const navigate = useNavigate()
  const [role, setRole] = useState<ParticipantRole>(
    roles.includes("BUYER") ? "BUYER" : "SELLER"
  )
  const [status, setStatus] = useState("")
  const [search, setSearch] = useState("")
  const [filterOpen, setFilterOpen] = useState(false)
  const [page, setPage] = useState(0)
  const query = useContracts(role, status, page)

  const partnerName = (item: Contract) =>
    (role === "BUYER" ? item.sellerName : item.buyerName) ??
    "Chưa có tên đối tác"

  const normalizedSearch = search.trim().toLowerCase()
  const visibleItems = (query.data?.content ?? []).filter((item) => {
    if (!normalizedSearch) return true
    return (
      item.id.toLowerCase().includes(normalizedSearch) ||
      partnerName(item).toLowerCase().includes(normalizedSearch)
    )
  })

  const statusLabel = filterStatusOptions.find((o) => o.value === status)?.label
  const chips: FilterChip[] = [
    {
      key: "role",
      label: role === "BUYER" ? "Vai trò: Bên mua" : "Vai trò: Bên bán",
    },
    ...(statusLabel
      ? [{ key: "status", label: `Trạng thái: ${statusLabel}`, removable: true }]
      : []),
  ]

  const moneyNode = (item: Contract) => {
    const total = decimalMoney(item.terms.totalContractValue)
    return total === null ? (
      "Chưa được cung cấp"
    ) : (
      <MoneyDisplay amount={total} />
    )
  }

  return (
    <AppPageShell>
      <title>Hợp đồng của tôi — AgriContract</title>

      <PageHeader
        title="Hợp đồng của tôi"
        subtitle="Theo dõi đề nghị, điều khoản và trạng thái kích hoạt của các hợp đồng bạn tham gia."
        action={
          <div className="flex flex-wrap items-center gap-2">
            <ContractExportsActions role={role} status={status} />
            {roles.includes("BUYER") ? (
              <Button size="lg" onClick={() => navigate("/contracts/new")}>
                <span>Tạo đề nghị hợp đồng</span>
              </Button>
            ) : null}
          </div>
        }
      />

      <FilterBar
        searchPlaceholder="Tìm theo mã hợp đồng hoặc tên đối tác..."
        searchValue={search}
        onSearchChange={setSearch}
        activeFilterCount={status ? 1 : 0}
        onFilterClick={() => setFilterOpen(true)}
        chips={chips}
        onChipRemove={(key) => {
          if (key === "status") {
            setStatus("")
            setPage(0)
          }
        }}
        resultsSummary={
          query.data
            ? `Hiển thị ${visibleItems.length} / ${query.data.content.length} hợp đồng trên trang này`
            : undefined
        }
      />

      <BottomSheet
        open={filterOpen}
        onOpenChange={setFilterOpen}
        title="Lọc hợp đồng"
        description="Chọn vai trò tham gia và trạng thái hợp đồng cần xem."
      >
        <div className="space-y-4">
          <SelectDropdown
            id="contract-role"
            label="Vai trò của bạn"
            value={role}
            options={roles
              .filter((r) => r === "BUYER" || r === "SELLER")
              .map((r) => ({
                value: r,
                label: r === "BUYER" ? "Bên mua" : "Bên bán",
              }))}
            onChange={(v) => {
              if (v === "BUYER" || v === "SELLER") {
                setRole(v)
                setPage(0)
              }
            }}
          />
          <SelectDropdown
            id="contract-status"
            label="Trạng thái"
            value={status || "ALL"}
            options={[
              { value: "ALL", label: "Tất cả trạng thái" },
              ...filterStatusOptions,
            ]}
            onChange={(v) => {
              setStatus(v === "ALL" ? "" : (v ?? ""))
              setPage(0)
            }}
          />
          <div className="flex justify-end gap-2 pt-2">
            {status ? (
              <Button
                variant="outline"
                onClick={() => {
                  setStatus("")
                  setPage(0)
                }}
              >
                <span>Xoá lọc</span>
              </Button>
            ) : null}
            <Button onClick={() => setFilterOpen(false)}>
              <span>Áp dụng</span>
            </Button>
          </div>
        </div>
      </BottomSheet>

      {query.isPending ? (
        <ContractLoading />
      ) : query.isError ? (
        <ContractFailure
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : !visibleItems.length ? (
        <EmptyState
          title="Chưa có hợp đồng"
          description="Không có hợp đồng phù hợp với vai trò và bộ lọc hiện tại."
        />
      ) : (
        <section className="overflow-hidden rounded-lg border border-border bg-surface divide-y divide-border-soft">
          {visibleItems.map((item) => (
            <ActionRow
              key={item.id}
              lead={<span className="ms text-xl">description</span>}
              title={
                <span
                  className="font-mono text-body-sm whitespace-nowrap"
                  title={item.id}
                >
                  {`HĐ ${item.id.slice(0, 8)}`}
                </span>
              }
              badge={<ContractBadge status={item.status} />}
              meta={
                <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span>{partnerName(item)}</span>
                  <span>·</span>
                  <span>{moneyNode(item)}</span>
                </span>
              }
              cta="Xem hợp đồng"
              to={`/contracts/${encodeURIComponent(item.id)}`}
            />
          ))}
        </section>
      )}

      {query.data && !query.isError && query.data.totalPages > 0 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(p) => setPage(p - 1)}
        />
      ) : null}
    </AppPageShell>
  )
}
