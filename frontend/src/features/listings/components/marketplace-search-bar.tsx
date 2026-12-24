import { ListingSearchCombobox } from "./listing-search-combobox"
import type { ListingSuggestion } from "../api/saved-listings"

interface MarketplaceSearchChip {
  key: "score" | "province"
  label: string
}

interface MarketplaceSearchBarProps {
  searchInput: string
  onSearchChange: (value: string) => void
  onSelectSuggestion: (suggestion: ListingSuggestion) => void
  activeFilterCount: number
  onOpenFilter: () => void
  chips: MarketplaceSearchChip[]
  onRemoveChip: (key: "score" | "province") => void
  resultsSummary?: string
}

export function MarketplaceSearchBar({
  searchInput,
  onSearchChange,
  onSelectSuggestion,
  activeFilterCount,
  onOpenFilter,
  chips,
  onRemoveChip,
  resultsSummary,
}: MarketplaceSearchBarProps) {
  return (
    <div className="space-y-3">
      <div className="flex gap-2.5">
        <ListingSearchCombobox
          value={searchInput}
          onChange={onSearchChange}
          onSelectSuggestion={onSelectSuggestion}
          className="flex-1"
        />
        <button
          type="button"
          onClick={onOpenFilter}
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
      </div>

      {chips.length > 0 ? (
        <div className="flex flex-wrap gap-2">
          {chips.map((chip) => (
            <span
              key={chip.key}
              className="inline-flex shrink-0 items-center gap-1.5 rounded-full bg-primary-tint px-3 py-1.5 text-caption font-medium text-primary"
            >
              <span>{chip.label}</span>
              <button
                type="button"
                aria-label={`Xoá ${chip.label}`}
                className="ms text-sm"
                onClick={() => onRemoveChip(chip.key)}
              >
                close
              </button>
            </span>
          ))}
        </div>
      ) : null}

      {resultsSummary ? (
        <p className="text-caption text-text-secondary">{resultsSummary}</p>
      ) : null}
    </div>
  )
}
