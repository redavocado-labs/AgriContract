import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import { ProductImagesField, type ProductImageItem } from "./product-images-field"

export interface CreateListingQualitySectionProps {
  coffeeType: "ROBUSTA" | "ARABICA"
  onCoffeeTypeChange: (value: "ROBUSTA" | "ARABICA") => void
  moisturePercent: string
  onMoisturePercentChange: (value: string) => void
  foreignMatterPercent: string
  onForeignMatterPercentChange: (value: string) => void
  blackBrokenPercent: string
  onBlackBrokenPercentChange: (value: string) => void
  packagingDeclaration: string
  onPackagingDeclarationChange: (value: string) => void
  warehouseLocation: string
  onWarehouseLocationChange: (value: string) => void
  estimatedAvailabilityDate: string
  onEstimatedAvailabilityDateChange: (value: string) => void
  images: ProductImageItem[]
  onAddImage: (image: ProductImageItem) => void
  onRemoveImage: (url: string) => void
  onUploadingChange: (uploading: boolean) => void
  busy: boolean
}

export function CreateListingQualitySection({
  coffeeType,
  onCoffeeTypeChange,
  moisturePercent,
  onMoisturePercentChange,
  foreignMatterPercent,
  onForeignMatterPercentChange,
  blackBrokenPercent,
  onBlackBrokenPercentChange,
  packagingDeclaration,
  onPackagingDeclarationChange,
  warehouseLocation,
  onWarehouseLocationChange,
  estimatedAvailabilityDate,
  onEstimatedAvailabilityDateChange,
  images,
  onAddImage,
  onRemoveImage,
  onUploadingChange,
  busy,
}: CreateListingQualitySectionProps) {
  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <h2 className="text-h3 font-bold text-text-primary">
        2. Chất lượng cam kết & đóng gói
      </h2>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
        <SelectDropdown
          id="listing-coffee-type"
          label="Loại cà phê"
          value={coffeeType}
          onChange={(v) => {
            if (v === "ROBUSTA" || v === "ARABICA") onCoffeeTypeChange(v)
          }}
          options={[
            { value: "ROBUSTA", label: "Robusta" },
            { value: "ARABICA", label: "Arabica" },
          ]}
          disabled={busy}
        />
        <TextInput
          id="listing-moisture"
          label="Độ ẩm tối đa (%)"
          value={moisturePercent}
          onChange={(e) => onMoisturePercentChange(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="listing-foreign"
          label="Tạp chất tối đa (%)"
          value={foreignMatterPercent}
          onChange={(e) => onForeignMatterPercentChange(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="listing-black-broken"
          label="Hạt đen, vỡ tối đa (%)"
          value={blackBrokenPercent}
          onChange={(e) => onBlackBrokenPercentChange(e.target.value)}
          required
          disabled={busy}
        />
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <TextInput
          id="listing-packaging"
          label="Quy cách đóng gói"
          value={packagingDeclaration}
          onChange={(e) => onPackagingDeclarationChange(e.target.value)}
          disabled={busy}
        />
        <TextInput
          id="listing-warehouse"
          label="Địa điểm kho"
          placeholder="Buôn Ma Thuột, Đắk Lắk"
          value={warehouseLocation}
          onChange={(e) => onWarehouseLocationChange(e.target.value)}
          disabled={busy}
        />
        <TextInput
          id="listing-avail-date"
          label="Ngày dự kiến có hàng"
          type="date"
          value={estimatedAvailabilityDate}
          onChange={(e) => onEstimatedAvailabilityDateChange(e.target.value)}
          disabled={busy}
        />
      </div>

      <ProductImagesField
        images={images}
        onAdd={onAddImage}
        onRemove={onRemoveImage}
        onUploadingChange={onUploadingChange}
        disabled={busy}
      />
    </section>
  )
}
