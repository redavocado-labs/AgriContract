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
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { AccountRow, StaffAccount } from "../api/staff"
import { useStaffAccounts } from "../hooks/use-staff"
import { getInspectorRowActions } from "../lib/available-actions"
import {
  formatInspectorLicenceValue,
  staffRoleLabel,
} from "../lib/presentation"
import { InspectorLicenceDialog } from "./inspector-licence-dialog"

export function InspectorLicencesWorkbench() {
  const viewerRoles = useAuthStore((state) => state.roles)
  const toast = useToast()

  const [searchInput, setSearchInput] = useState("")
  const [debouncedQuery, setDebouncedQuery] = useState("")
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<AccountRow | null>(null)
  const [lastSaved, setLastSaved] = useState<StaffAccount | null>(null)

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
    role: "INSPECTOR",
    q: effectiveQuery,
    page,
    size: 20,
  })

  const rows = query.data?.content ?? []

  const columns: DataTableColumn<AccountRow>[] = [
    {
      key: "name",
      header: "Giám định viên",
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
      width: "minmax(190px, 1fr)",
      align: "right",
      render: (row) => {
        const actions = getInspectorRowActions(row, viewerRoles)
        if (!actions.canSetLicence) return null
        return (
          <Button
            type="button"
            variant="outline"
            onClick={() => setSelected(row)}
            className="w-full md:w-auto"
          >
            <span>Nhập hạn giấy phép</span>
          </Button>
        )
      },
    },
  ]

  function handleSaved(account: StaffAccount) {
    setLastSaved(account)
    toast.add({
      title: `Đã lưu hạn giấy phép cho ${account.displayName}`,
      type: "success",
    })
  }

  return (
    <div className="space-y-6">
      {lastSaved ? (
        <Banner variant="success" role="status">
          <div className="space-y-1">
            <p className="font-semibold">
              {`Đã cập nhật giấy phép: ${lastSaved.displayName} (${lastSaved.email})`}
            </p>
            <p>
              {`Hạn giấy phép đã lưu: ${formatInspectorLicenceValue(lastSaved.authorizationExpiresAt)}`}
            </p>
          </div>
        </Banner>
      ) : null}

      <section
        aria-labelledby="inspector-filter-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <h2
          id="inspector-filter-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Tìm giám định viên
        </h2>
        <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-end">
          <TextInput
            id="inspector-search-input"
            label="Tên giám định viên"
            placeholder="Nhập từ 2 ký tự"
            value={searchInput}
            onChange={(event) => setSearchInput(event.target.value)}
            error={
              searchTooShort
                ? "Nhập ít nhất 2 ký tự để tìm theo tên."
                : undefined
            }
          />
          {searchInput ? (
            <Button
              type="button"
              variant="outline"
              onClick={() => {
                setSearchInput("")
                setDebouncedQuery("")
                setPage(0)
              }}
              className="w-full sm:w-auto"
            >
              <span>Xoá tìm kiếm</span>
            </Button>
          ) : null}
        </div>
      </section>

      <section
        aria-labelledby="inspector-list-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5"
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2
            id="inspector-list-heading"
            className="text-h2 font-bold text-text-primary"
          >
            Danh sách giám định viên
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
            title="Chưa tải được danh sách giám định viên"
            onRetry={() => void query.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="assignment_turned_in"
            title="Chưa có giám định viên phù hợp"
            description={
              effectiveQuery
                ? "Thử đổi từ khoá tìm kiếm để xem các tài khoản khác."
                : "Khi quản trị viên tạo tài khoản giám định viên, danh sách sẽ xuất hiện tại đây."
            }
            actionLabel={effectiveQuery ? "Xoá tìm kiếm" : undefined}
            onAction={
              effectiveQuery
                ? () => {
                    setSearchInput("")
                    setDebouncedQuery("")
                    setPage(0)
                  }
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

      <InspectorLicenceDialog
        open={selected !== null}
        account={selected}
        onOpenChange={(nextOpen) => {
          if (!nextOpen) setSelected(null)
        }}
        onSaved={handleSaved}
      />
    </div>
  )
}
