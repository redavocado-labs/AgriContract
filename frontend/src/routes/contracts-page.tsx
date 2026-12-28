import { useEffect, useState } from "react"
import { useNavigate, useSearchParams } from "react-router-dom"

import { ContractExportsActions } from "@/features/contracts/components/contract-exports-actions"
import { ContractsFilterSheet } from "@/features/contracts/components/contracts-filter-sheet"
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
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { ActionRow } from "@/shared/ui/action-row"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { FilterBar, type FilterChip } from "@/shared/ui/filter-bar"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { PageHeader } from "@/shared/ui/page-header"
import { Pagination } from "@/shared/ui/pagination"

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/

export function ContractsPage() {
  const { roles } = useAuthStore()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()

  const defaultRole: ParticipantRole = roles.includes("BUYER") ? "BUYER" : "SELLER"
  const rawRole = searchParams.get("role")
  const role: ParticipantRole =
    (rawRole === "BUYER" || rawRole === "SELLER") && roles.includes(rawRole)
      ? rawRole
      : defaultRole
  const status = searchParams.get("status") ?? ""
  const urlQ = searchParams.get("q") ?? ""
  const needsMySignature = searchParams.get("needsMySignature") === "true"
  const from = DATE_RE.test(searchParams.get("from") ?? "")
    ? (searchParams.get("from") ?? "")
    : ""
  const to = DATE_RE.test(searchParams.get("to") ?? "")
    ? (searchParams.get("to") ?? "")
    : ""
  const rawPage = Number(searchParams.get("page") ?? "0")
  const page = Number.isInteger(rawPage) && rawPage >= 0 ? rawPage : 0

  const [searchInput, setSearchInput] = useState(urlQ)
  const [filterOpen, setFilterOpen] = useState(false)

  useEffect(() => {
    setSearchInput(urlQ)
  }, [urlQ])

  function updateParams(
    updates: Record<string, string | null>,
    resetPage = true
  ) {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        for (const [key, value] of Object.entries(updates)) {
          if (value === null || value === "") next.delete(key)
          else next.set(key, value)
        }
        if (resetPage) next.delete("page")
        return next
      },
      { replace: true }
    )
  }

  useEffect(() => {
    const trimmed = searchInput.trim().slice(0, 100)
    if (trimmed === urlQ) return
    const timer = setTimeout(() => {
      updateParams({ q: trimmed || null }, true)
    }, 300)
    return () => clearTimeout(timer)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchInput, urlQ])

  const dateRangeInvalid = Boolean(from && to && from > to)

  const query = useContracts(
    {
      role,
      status: status || undefined,
      q: urlQ || undefined,
      needsMySignature: needsMySignature || undefined,
      from: from || undefined,
      to: to || undefined,
      page,
    },
    !dateRangeInvalid
  )

  const items = query.data?.content ?? []
  const partnerName = (item: Contract) =>
    (role === "BUYER" ? item.sellerName : item.buyerName) ??
    "Chưa có tên đối tác"

  const statusLabel = filterStatusOptions.find((o) => o.value === status)?.label
  const chips: FilterChip[] = [
    {
      key: "role",
      label: role === "BUYER" ? "Vai trò: Bên mua" : "Vai trò: Bên bán",
    },
    ...(statusLabel
      ? [{ key: "status", label: `Trạng thái: ${statusLabel}`, removable: true }]
      : []),
    ...(needsMySignature
      ? [{ key: "needsMySignature", label: "Cần tôi ký", removable: true }]
      : []),
    ...(from
      ? [{ key: "from", label: `Từ: ${vietnamTime(from)}`, removable: true }]
      : []),
    ...(to ? [{ key: "to", label: `Đến: ${vietnamTime(to)}`, removable: true }] : []),
  ]

  const activeFilterCount =
    (status ? 1 : 0) +
    (needsMySignature ? 1 : 0) +
    (from ? 1 : 0) +
    (to ? 1 : 0)

  function clearAllFilters() {
    setSearchInput("")
    updateParams(
      {
        status: null,
        q: null,
        needsMySignature: null,
        from: null,
        to: null,
      },
      true
    )
  }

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
        wideAction
        subtitle="Theo dõi đề nghị, điều khoản và trạng thái kích hoạt của các hợp đồng bạn tham gia."
        action={
          <div className="flex flex-wrap items-center gap-2 [&>button]:grow sm:[&>button]:grow-0">
            <ContractExportsActions
              role={role}
              status={status}
              q={urlQ || undefined}
              needsMySignature={needsMySignature}
              filterFrom={from || undefined}
              filterTo={to || undefined}
            />
            {roles.includes("BUYER") ? (
              <Button size="lg" onClick={() => navigate("/contracts/new")}>
                <span>Tạo đề nghị hợp đồng</span>
              </Button>
            ) : null}
          </div>
        }
      />

      <FilterBar
        searchPlaceholder="Tìm theo tên hàng hoặc tên đối tác"
        searchValue={searchInput}
        onSearchChange={setSearchInput}
        activeFilterCount={activeFilterCount}
        onFilterClick={() => setFilterOpen(true)}
        chips={chips}
        onChipRemove={(key) => {
          if (
            key === "status" ||
            key === "needsMySignature" ||
            key === "from" ||
            key === "to"
          ) {
            updateParams({ [key]: null }, true)
          }
        }}
        resultsSummary={
          query.data
            ? `${query.data.totalElements} hợp đồng phù hợp`
            : undefined
        }
      />

      {dateRangeInvalid ? (
        <Banner role="alert" variant="danger">
          Ngày bắt đầu phải nhỏ hơn hoặc bằng ngày kết thúc.
        </Banner>
      ) : null}

      <ContractsFilterSheet
        open={filterOpen}
        onOpenChange={setFilterOpen}
        availableRoles={roles}
        role={role}
        status={status}
        needsMySignature={needsMySignature}
        from={from}
        to={to}
        dateRangeInvalid={dateRangeInvalid}
        hasActiveFilters={activeFilterCount > 0 || Boolean(urlQ)}
        onRoleChange={(next) => updateParams({ role: next }, true)}
        onStatusChange={(next) => updateParams({ status: next }, true)}
        onNeedsMySignatureChange={(checked) =>
          updateParams({ needsMySignature: checked ? "true" : null }, true)
        }
        onFromChange={(next) => updateParams({ from: next }, true)}
        onToChange={(next) => updateParams({ to: next }, true)}
        onClearAll={clearAllFilters}
      />

      {dateRangeInvalid ? null : query.isPending ? (
        <ContractLoading />
      ) : query.isError ? (
        <ContractFailure
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : !items.length ? (
        <EmptyState
          title="Chưa có hợp đồng"
          description="Không có hợp đồng phù hợp với vai trò và bộ lọc hiện tại."
          actionLabel={activeFilterCount > 0 || urlQ ? "Xoá lọc" : undefined}
          onAction={activeFilterCount > 0 || urlQ ? clearAllFilters : undefined}
        />
      ) : (
        <section className="divide-y divide-border-soft overflow-hidden rounded-lg border border-border bg-surface">
          {items.map((item) => (
            <ActionRow
              key={item.id}
              lead={<span className="ms text-xl">description</span>}
              title={
                <span
                  className="whitespace-nowrap font-mono text-body-sm"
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

      {query.data && !query.isError && query.data.totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(nextPage) =>
            updateParams(
              { page: nextPage > 1 ? String(nextPage - 1) : null },
              false
            )
          }
        />
      ) : null}
    </AppPageShell>
  )
}
