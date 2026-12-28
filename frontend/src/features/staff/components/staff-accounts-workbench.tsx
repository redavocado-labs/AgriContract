import { useEffect, useState } from "react"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type {
  AccountRow,
  StaffAccount,
  StaffFilterRole,
} from "../api/staff"
import { useStaffAccounts } from "../hooks/use-staff"
import {
  canCreateStaffAccount,
  getStaffRowActions,
} from "../lib/available-actions"
import {
  formatStaffAccountState,
  staffRoleLabel,
} from "../lib/presentation"
import { CreateStaffDialog } from "./create-staff-dialog"
import { StaffAccountFilters } from "./staff-account-filters"
import { StaffLockDialog, type StaffLockMode } from "./staff-lock-dialog"

interface StaffAccountsWorkbenchProps {
  createOpen: boolean
  onCreateOpenChange: (open: boolean) => void
}

export function StaffAccountsWorkbench({
  createOpen,
  onCreateOpenChange,
}: StaffAccountsWorkbenchProps) {
  const viewerUserId = useAuthStore((state) => state.userId)
  const viewerRoles = useAuthStore((state) => state.roles)
  const toast = useToast()

  const [role, setRole] = useState<StaffFilterRole>("OPERATOR")
  const [searchInput, setSearchInput] = useState("")
  const [debouncedQuery, setDebouncedQuery] = useState("")
  const [page, setPage] = useState(0)

  const [lockTarget, setLockTarget] = useState<{
    account: AccountRow
    mode: StaffLockMode
  } | null>(null)
  const [lastOutcome, setLastOutcome] = useState<{
    actionLabel: string
    account: StaffAccount
  } | null>(null)

  useEffect(() => {
    const timer = setTimeout(() => {
      setDebouncedQuery(searchInput.trim())
      setPage(0)
    }, 250)
    return () => clearTimeout(timer)
  }, [searchInput])

  const trimmedInput = searchInput.trim()
  const searchTooShort = trimmedInput.length === 1
  const effectiveQuery = debouncedQuery.length >= 2 ? debouncedQuery : undefined

  const query = useStaffAccounts({
    role,
    q: effectiveQuery,
    page,
    size: 20,
  })

  const rows = query.data?.content ?? []
  const canCreate = canCreateStaffAccount(viewerRoles)

  const columns: DataTableColumn<AccountRow>[] = [
    {
      key: "name",
      header: "Tên nhân viên",
      stackPlain: true,
      width: "minmax(180px, 1.4fr)",
      render: (row) => (
        <span className="font-medium text-text-primary">
          {row.organizationName}
        </span>
      ),
    },
    {
      key: "role",
      header: "Vai trò",
      width: "minmax(140px, 0.9fr)",
      render: (row) => (
        <StatusBadge variant="neutral">{staffRoleLabel(row.role)}</StatusBadge>
      ),
    },
    {
      key: "actions",
      header: "Thao tác",
      stackPlain: true,
      width: "minmax(200px, 1.1fr)",
      align: "right",
      render: (row) => {
        const actions = getStaffRowActions(row, viewerUserId, viewerRoles)
        if (actions.isSelf) {
          return (
            <span className="text-caption text-text-muted">
              Tài khoản của bạn
            </span>
          )
        }
        return (
          <div className="flex gap-2 md:justify-end [&>button]:grow md:[&>button]:grow-0">
            {actions.canLock ? (
              <Button
                type="button"
                variant="destructive"
                onClick={() => setLockTarget({ account: row, mode: "lock" })}
              >
                <span>Khoá</span>
              </Button>
            ) : null}
            {actions.canUnlock ? (
              <Button
                type="button"
                variant="outline"
                onClick={() => setLockTarget({ account: row, mode: "unlock" })}
              >
                <span>Mở khoá</span>
              </Button>
            ) : null}
          </div>
        )
      },
    },
  ]

  function clearSearch() {
    setSearchInput("")
    setDebouncedQuery("")
    setPage(0)
  }

  function handleCreated(account: StaffAccount) {
    setRole(account.role)
    setPage(0)
    setLastOutcome({
      actionLabel: "Đã tạo tài khoản nhân viên",
      account,
    })
    toast.add({
      title: `Đã tạo tài khoản ${account.displayName}`,
      type: "success",
    })
  }

  function handleLockCompleted(account: StaffAccount, mode: StaffLockMode) {
    setLastOutcome({
      actionLabel:
        mode === "lock" ? "Đã khoá tài khoản" : "Đã mở khoá tài khoản",
      account,
    })
    toast.add({
      title:
        mode === "lock"
          ? `Đã khoá tài khoản ${account.displayName}`
          : `Đã mở khoá tài khoản ${account.displayName}`,
      type: "success",
    })
  }

  return (
    <div className="space-y-6">
      {lastOutcome ? (
        <Banner
          variant={lastOutcome.account.enabled ? "success" : "warning"}
          role="status"
        >
          <div className="space-y-1">
            <p className="font-semibold">
              {`${lastOutcome.actionLabel}: ${lastOutcome.account.displayName} (${lastOutcome.account.email})`}
            </p>
            <p>
              {`${staffRoleLabel(lastOutcome.account.role)} · ${formatStaffAccountState(lastOutcome.account)}`}
            </p>
          </div>
        </Banner>
      ) : null}

      <StaffAccountFilters
        role={role}
        onRoleChange={(nextRole) => {
          setRole(nextRole)
          setPage(0)
        }}
        searchInput={searchInput}
        onSearchChange={setSearchInput}
        onClearSearch={clearSearch}
        searchTooShort={searchTooShort}
      />

      <section
        aria-labelledby="staff-list-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2
            id="staff-list-heading"
            className="text-h2 font-bold text-text-primary"
          >
            {`Danh sách ${staffRoleLabel(role)}`}
          </h2>
          {query.data ? (
            <span className="whitespace-nowrap text-meta text-text-secondary">
              {`${query.data.totalElements} tài khoản`}
            </span>
          ) : null}
        </div>

        {query.isPending ? (
          <div className="space-y-3">
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
          </div>
        ) : query.isError ? (
          <ErrorState
            error={query.error}
            title="Chưa tải được danh sách tài khoản nhân viên"
            onRetry={() => void query.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="groups"
            title="Không có tài khoản nhân viên phù hợp"
            description={
              effectiveQuery
                ? "Thử đổi từ khoá tìm kiếm hoặc chọn vai trò khác."
                : `Chưa có tài khoản nào thuộc vai trò ${staffRoleLabel(role)}.`
            }
            actionLabel={
              effectiveQuery
                ? "Xoá tìm kiếm"
                : canCreate
                  ? "Tạo tài khoản"
                  : undefined
            }
            onAction={
              effectiveQuery
                ? clearSearch
                : canCreate
                  ? () => onCreateOpenChange(true)
                  : undefined
            }
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <DataTable
                columns={columns}
                rows={rows}
                rowKey={(row) => row.userId}
                stackBelow="md"
                className="w-full"
              />
            </div>

            {query.data && query.data.totalPages > 1 ? (
              <Pagination
                page={page + 1}
                totalPages={query.data.totalPages}
                onPageChange={(nextPage) => setPage(nextPage - 1)}
              />
            ) : null}
          </>
        )}
      </section>

      <CreateStaffDialog
        open={createOpen}
        onOpenChange={onCreateOpenChange}
        onCreated={handleCreated}
      />

      <StaffLockDialog
        open={lockTarget !== null}
        mode={lockTarget?.mode ?? "lock"}
        account={lockTarget?.account ?? null}
        onOpenChange={(nextOpen) => {
          if (!nextOpen) setLockTarget(null)
        }}
        onCompleted={handleLockCompleted}
      />
    </div>
  )
}
