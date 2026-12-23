import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { staffFilterRoles, type StaffFilterRole } from "../api/staff"
import { staffRoleLabel } from "../lib/presentation"

const ROLE_FILTER_OPTIONS = staffFilterRoles.map((role) => ({
  key: role,
  label: staffRoleLabel(role),
}))

interface StaffAccountFiltersProps {
  role: StaffFilterRole
  onRoleChange: (role: StaffFilterRole) => void
  searchInput: string
  onSearchChange: (value: string) => void
  onClearSearch: () => void
  searchTooShort: boolean
}

export function StaffAccountFilters({
  role,
  onRoleChange,
  searchInput,
  onSearchChange,
  onClearSearch,
  searchTooShort,
}: StaffAccountFiltersProps) {
  return (
    <section
      aria-labelledby="staff-filter-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <h2
        id="staff-filter-heading"
        className="text-h2 font-bold text-text-primary"
      >
        Bộ lọc danh sách
      </h2>

      <div className="overflow-x-auto pb-1">
        <SegmentedControl
          options={ROLE_FILTER_OPTIONS}
          value={role}
          onChange={(value) => onRoleChange(value as StaffFilterRole)}
          aria-label="Lọc theo vai trò nhân viên"
        />
      </div>

      <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-end">
        <TextInput
          id="staff-search-input"
          label="Tìm theo tên"
          placeholder="Nhập tối thiểu 2 ký tự (bỏ trống để xem tất cả)"
          value={searchInput}
          onChange={(event) => onSearchChange(event.target.value)}
          error={
            searchTooShort ? "Nhập ít nhất 2 ký tự để tìm theo tên." : undefined
          }
        />
        {searchInput ? (
          <Button
            type="button"
            variant="outline"
            onClick={onClearSearch}
            className="w-full sm:w-auto"
          >
            <span>Xoá tìm kiếm</span>
          </Button>
        ) : null}
      </div>
    </section>
  )
}
