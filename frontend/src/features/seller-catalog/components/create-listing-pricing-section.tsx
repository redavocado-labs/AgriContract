import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import type { CategorySummary } from "../api/catalog"

export interface CreateListingPricingSectionProps {
  productName: string
  onProductNameChange: (value: string) => void
  categories: CategorySummary[]
  resolvedCategoryId: string
  onCategoryIdChange: (value: string) => void
  offeredQuantity: string
  onOfferedQuantityChange: (value: string) => void
  minOrderQuantity: string
  onMinOrderQuantityChange: (value: string) => void
  askingPrice: string
  onAskingPriceChange: (value: string) => void
  regionText: string
  onRegionTextChange: (value: string) => void
  cropYear: string
  onCropYearChange: (value: string) => void
  harvestSeason: string
  onHarvestSeasonChange: (value: string) => void
  busy: boolean
}

export function CreateListingPricingSection({
  productName,
  onProductNameChange,
  categories,
  resolvedCategoryId,
  onCategoryIdChange,
  offeredQuantity,
  onOfferedQuantityChange,
  minOrderQuantity,
  onMinOrderQuantityChange,
  askingPrice,
  onAskingPriceChange,
  regionText,
  onRegionTextChange,
  cropYear,
  onCropYearChange,
  harvestSeason,
  onHarvestSeasonChange,
  busy,
}: CreateListingPricingSectionProps) {
  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <h2 className="text-h3 font-bold text-text-primary">
        1. Thông tin sản phẩm & chào bán
      </h2>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <TextInput
          id="listing-product-name"
          label="Tên sản phẩm"
          placeholder="Ví dụ: Cà phê nhân xô Robusta sàn 16"
          value={productName}
          onChange={(e) => onProductNameChange(e.target.value)}
          required
          disabled={busy}
        />
        <SelectDropdown
          id="listing-category"
          label="Danh mục"
          value={resolvedCategoryId || null}
          onChange={(v) => onCategoryIdChange(v ?? "")}
          options={categories.map((c) => ({ value: c.categoryId, label: c.name }))}
          disabled={busy || categories.length === 0}
        />
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <TextInput
          id="listing-qty"
          label="Khối lượng chào bán (kg)"
          inputMode="numeric"
          placeholder="10000"
          value={offeredQuantity}
          onChange={(e) => onOfferedQuantityChange(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="listing-min-qty"
          label="Đặt tối thiểu (kg)"
          inputMode="numeric"
          placeholder="1000"
          value={minOrderQuantity}
          onChange={(e) => onMinOrderQuantityChange(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="listing-price"
          label="Đơn giá chào bán (₫/kg)"
          inputMode="numeric"
          placeholder="118000"
          value={askingPrice}
          onChange={(e) => onAskingPriceChange(e.target.value)}
          required
          disabled={busy}
        />
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <TextInput
          id="listing-region"
          label="Vùng nguyên liệu"
          value={regionText}
          onChange={(e) => onRegionTextChange(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="listing-crop-year"
          label="Niên vụ"
          inputMode="numeric"
          value={cropYear}
          onChange={(e) => onCropYearChange(e.target.value)}
          disabled={busy}
        />
        <TextInput
          id="listing-harvest-season"
          label="Mùa thu hoạch"
          value={harvestSeason}
          onChange={(e) => onHarvestSeasonChange(e.target.value)}
          disabled={busy}
        />
      </div>
    </section>
  )
}
