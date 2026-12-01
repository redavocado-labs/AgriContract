import type { ReactNode } from "react"

import { cn } from "@/shared/lib/utils"
import { SearchInput } from "@/shared/ui/search-input"

interface FilterChip {
  key: string
  label: string
  removable?: boolean
}

interface FilterBarProps {
  searchPlaceholder?: string
  searchValue?: string
  onSearchChange?: (value: string) => void
  activeFilterCount?: number
  onFilterClick?: () => void
  chips?: FilterChip[]
  onChipRemove?: (key: string) => void
  resultsSummary?: ReactNode
  className?: string
}

/** Thanh tìm kiếm + nút mở bộ lọc + chip đang chọn, dùng thống nhất trên các danh sách. */
function FilterBar({
  searchPlaceholder = "Tìm kiếm...",
  searchValue,
  onSearchChange,
  activeFilterCount = 0,
  onFilterClick,
  chips,
  onChipRemove,
  resultsSummary,
  className,
}: FilterBarProps) {
  return (
    <div className={cn("flex flex-col gap-3", className)}>
      <div className="flex gap-2.5">
        <SearchInput
          placeholder={searchPlaceholder}
          value={searchValue}
          onChange={onSearchChange ? (e) => onSearchChange(e.target.value) : undefined}
          className="flex-1"
        />
        {onFilterClick ? (
          <button
            type="button"
            onClick={onFilterClick}
            className="flex h-11 shrink-0 items-center gap-1.5 rounded-md border border-border bg-surface px-3.5 text-body-sm font-medium text-text-primary transition-colors hover:bg-surface-muted"
          >
            <span className="ms text-lg text-text-secondary" aria-hidden="true">
              tune
            </span>
            <span>Bộ lọc</span>
            {activeFilterCount > 0 ? (
              <span className="flex size-5 items-center justify-center rounded-full bg-primary text-micro font-medium text-primary-foreground">
                {activeFilterCount}
              </span>
            ) : null}
          </button>
        ) : null}
      </div>
      {chips?.length ? (
        <div className="flex gap-2 overflow-x-auto">
          {chips.map((chip) => (
            <span
              key={chip.key}
              className="inline-flex shrink-0 items-center gap-1.5 rounded-full bg-primary-tint px-3 py-1.5 text-caption font-medium text-primary"
            >
              <span>{chip.label}</span>
              {chip.removable ? (
                <button
                  type="button"
                  onClick={() => onChipRemove?.(chip.key)}
                  aria-label={`Xoá ${chip.label}`}
                  className="ms text-sm"
                >
                  close
                </button>
              ) : null}
            </span>
          ))}
        </div>
      ) : null}
      {resultsSummary ? (
        <div className="text-caption text-text-secondary">{resultsSummary}</div>
      ) : null}
    </div>
  )
}

export { FilterBar }
export type { FilterChip }
