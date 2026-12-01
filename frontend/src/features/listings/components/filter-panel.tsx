import { cn } from "@/shared/lib/utils"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { TextInput } from "@/shared/ui/text-input"

interface FilterOption {
  value: string
  label: string
}

interface ListingFilterState {
  query: string
  provinces: string[]
  eudrOnly: boolean
}

interface FilterPanelProps {
  value: ListingFilterState
  provinceOptions: FilterOption[]
  onChange: (next: ListingFilterState) => void
  onReset: () => void
  className?: string
}

function FilterFields({
  value,
  provinceOptions,
  onChange,
  onReset,
}: Omit<FilterPanelProps, "className">) {
  const toggleProvince = (province: string, checked: boolean) => {
    const nextProvinces = checked
      ? [...value.provinces, province]
      : value.provinces.filter((item) => item !== province)
    onChange({ ...value, provinces: nextProvinces })
  }

  return (
    <div className="space-y-5">
      <TextInput
        label="Tìm sản phẩm hoặc vùng trồng"
        placeholder="VD: Robusta Buôn Hồ"
        value={value.query}
        onChange={(event) => onChange({ ...value, query: event.target.value })}
      />

      <fieldset className="space-y-2.5">
        <legend className="text-body-sm font-semibold text-text-primary">
          Vùng trồng
        </legend>
        <div className="space-y-2">
          {provinceOptions.map((option) => (
            <Checkbox
              key={option.value}
              label={option.label}
              checked={value.provinces.includes(option.value)}
              onCheckedChange={(checked) =>
                toggleProvince(option.value, Boolean(checked))
              }
            />
          ))}
        </div>
      </fieldset>

      <fieldset className="space-y-2.5 border-t border-border-soft pt-4">
        <legend className="text-body-sm font-semibold text-text-primary">
          Sàng lọc rừng (EUDR)
        </legend>
        <Checkbox
          label="Chỉ hiện tin đạt sàng lọc rừng"
          checked={value.eudrOnly}
          onCheckedChange={(checked) =>
            onChange({ ...value, eudrOnly: Boolean(checked) })
          }
        />
      </fieldset>

      <Button type="button" variant="outline" fullWidth onClick={onReset}>
        <span>Xoá lọc</span>
      </Button>
    </div>
  )
}

function FilterPanel({
  value,
  provinceOptions,
  onChange,
  onReset,
  className,
}: FilterPanelProps) {
  const activeCount =
    (value.query.trim() ? 1 : 0) +
    value.provinces.length +
    (value.eudrOnly ? 1 : 0)

  return (
    <aside data-slot="filter-panel" className={cn("min-w-0", className)}>
      {/* Mobile collapsible block, closed by default (rule M-06) */}
      <details className="rounded-lg border border-border bg-surface lg:hidden">
        <summary className="flex min-h-12 cursor-pointer list-none items-center justify-between px-5 py-3 text-body-sm font-semibold text-text-primary">
          <span>{activeCount > 0 ? `Bộ lọc (${activeCount})` : "Bộ lọc"}</span>
          <span className="ms text-xl text-text-secondary">tune</span>
        </summary>
        <div className="border-t border-border-soft p-5">
          <FilterFields
            value={value}
            provinceOptions={provinceOptions}
            onChange={onChange}
            onReset={onReset}
          />
        </div>
      </details>

      {/* Desktop fixed sidebar panel */}
      <div className="hidden rounded-lg border border-border bg-surface p-5 lg:block">
        <h2 className="mb-4 text-h2 font-bold text-text-primary">Bộ lọc</h2>
        <FilterFields
          value={value}
          provinceOptions={provinceOptions}
          onChange={onChange}
          onReset={onReset}
        />
      </div>
    </aside>
  )
}

export { FilterPanel }
export type { FilterOption, FilterPanelProps, ListingFilterState }
