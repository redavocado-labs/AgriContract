import { useState, type FormEvent } from "react"
import { Link, useNavigate } from "react-router-dom"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage } from "../api/catalog"
import {
  useApprovedCategories,
  useCreateProduct,
  useCreateSellerListing,
  useMyPlots,
} from "../hooks/use-seller-catalog"
import { PROVINCE_LABELS } from "../lib/provinces"

export function CreateListingForm() {
  const navigate = useNavigate()
  const toast = useToast()
  const categoriesQuery = useApprovedCategories()
  const plotsQuery = useMyPlots(0)
  const createProductMutation = useCreateProduct()
  const createListingMutation = useCreateSellerListing()

  const categories = categoriesQuery.data ?? []
  const plots = plotsQuery.data?.content ?? []
  const eligiblePlots = plots.filter((p) => p.geoVerificationStatus !== "PENDING")

  const [categoryId, setCategoryId] = useState("")
  const [productName, setProductName] = useState("")
  const [coffeeType, setCoffeeType] = useState<"ROBUSTA" | "ARABICA">("ROBUSTA")
  const [offeredQuantity, setOfferedQuantity] = useState("")
  const [minOrderQuantity, setMinOrderQuantity] = useState("")
  const [askingPrice, setAskingPrice] = useState("")
  const [regionText, setRegionText] = useState("Đắk Lắk")
  const [moisturePercent, setMoisturePercent] = useState("12.5")
  const [foreignMatterPercent, setForeignMatterPercent] = useState("0.5")
  const [blackBrokenPercent, setBlackBrokenPercent] = useState("5")
  const [cropYear, setCropYear] = useState(String(new Date().getFullYear()))
  const [harvestSeason, setHarvestSeason] = useState("2026/27")
  const [packagingDeclaration, setPackagingDeclaration] = useState(
    "Bao đay 60 kg, may miệng, có thẻ lô"
  )
  const [warehouseLocation, setWarehouseLocation] = useState("")
  const [estimatedAvailabilityDate, setEstimatedAvailabilityDate] = useState("")
  const [imageUrlsText, setImageUrlsText] = useState("")
  const [selectedPlots, setSelectedPlots] = useState<string[]>([])
  const [error, setError] = useState("")

  const resolvedCategoryId = categoryId || categories[0]?.categoryId || ""
  const busy = createProductMutation.isPending || createListingMutation.isPending

  function togglePlot(id: string) {
    setSelectedPlots((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    )
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    setError("")

    const qty = Number(offeredQuantity)
    const minQty = Number(minOrderQuantity)
    const priceNum = Number(askingPrice.replace(/[.,\s]/g, ""))
    const moisture = Number(moisturePercent)
    const foreignMatter = Number(foreignMatterPercent)
    const blackBroken = Number(blackBrokenPercent)
    const yearNum = cropYear.trim() ? Number(cropYear) : undefined
    const imageUrls = imageUrlsText
      .split("\n")
      .map((line) => line.trim())
      .filter(Boolean)

    if (!resolvedCategoryId) {
      setError("Chưa có danh mục được duyệt để tạo sản phẩm.")
      return
    }
    if (!productName.trim()) {
      setError("Nhập tên sản phẩm chào bán.")
      return
    }
    if (!Number.isFinite(qty) || qty <= 0) {
      setError("Nhập khối lượng chào bán hợp lệ (> 0 kg).")
      return
    }
    if (!Number.isFinite(minQty) || minQty <= 0 || minQty > qty) {
      setError("Khối lượng đặt tối thiểu phải lớn hơn 0 và không vượt khối lượng chào bán.")
      return
    }
    if (!Number.isFinite(priceNum) || priceNum <= 0) {
      setError("Nhập đơn giá chào bán hợp lệ (₫/kg).")
      return
    }
    if (selectedPlots.length === 0) {
      setError("Chọn ít nhất một lô đất đã kiểm tra để gắn vào tin bán.")
      return
    }
    if (imageUrls.length > 5) {
      setError("Tối đa 5 đường dẫn ảnh sản phẩm.")
      return
    }

    try {
      const product = await createProductMutation.mutateAsync({
        name: productName.trim(),
        unit: "KG",
        categoryId: resolvedCategoryId,
        imageUrls,
        cropYear: yearNum && Number.isInteger(yearNum) ? yearNum : undefined,
        harvestSeason: harvestSeason.trim() || undefined,
      })

      const listing = await createListingMutation.mutateAsync({
        input: {
          productId: product.productId,
          productName: productName.trim(),
          offeredQuantity: qty,
          minOrderQuantity: minQty,
          askingUnitPrice: `${Math.round(priceNum)}.00`,
          registryEntryIds: selectedPlots,
          regionText: regionText.trim(),
          declaredQualitySpec: {
            commodity: "COFFEE",
            type: coffeeType,
            moisturePercent: moisture,
            foreignMatterPercent: foreignMatter,
            blackBrokenBeansPercent: blackBroken,
          },
          packagingDeclaration: packagingDeclaration.trim() || undefined,
          warehouseLocation: warehouseLocation.trim() || undefined,
          estimatedAvailabilityDate: estimatedAvailabilityDate || undefined,
        },
        idempotencyKey: newIdempotencyKey(),
      })

      toast.add({ title: "Đã tạo tin bán mới thành công.", type: "success" })
      navigate(`/listings/${encodeURIComponent(listing.listingId)}`)
    } catch (failure) {
      setError(catalogErrorMessage(failure))
    }
  }

  return (
    <form className="space-y-6" onSubmit={(e) => void handleSubmit(e)}>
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
            onChange={(e) => setProductName(e.target.value)}
            required
            disabled={busy}
          />
          <SelectDropdown
            id="listing-category"
            label="Danh mục"
            value={resolvedCategoryId || null}
            onChange={(v) => setCategoryId(v ?? "")}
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
            onChange={(e) => setOfferedQuantity(e.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="listing-min-qty"
            label="Đặt tối thiểu (kg)"
            inputMode="numeric"
            placeholder="1000"
            value={minOrderQuantity}
            onChange={(e) => setMinOrderQuantity(e.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="listing-price"
            label="Đơn giá chào bán (₫/kg)"
            inputMode="numeric"
            placeholder="118000"
            value={askingPrice}
            onChange={(e) => setAskingPrice(e.target.value)}
            required
            disabled={busy}
          />
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
          <TextInput
            id="listing-region"
            label="Vùng nguyên liệu"
            value={regionText}
            onChange={(e) => setRegionText(e.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="listing-crop-year"
            label="Niên vụ"
            inputMode="numeric"
            value={cropYear}
            onChange={(e) => setCropYear(e.target.value)}
            disabled={busy}
          />
          <TextInput
            id="listing-harvest-season"
            label="Mùa thu hoạch"
            value={harvestSeason}
            onChange={(e) => setHarvestSeason(e.target.value)}
            disabled={busy}
          />
        </div>
      </section>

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
              if (v === "ROBUSTA" || v === "ARABICA") setCoffeeType(v)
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
            onChange={(e) => setMoisturePercent(e.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="listing-foreign"
            label="Tạp chất tối đa (%)"
            value={foreignMatterPercent}
            onChange={(e) => setForeignMatterPercent(e.target.value)}
            required
            disabled={busy}
          />
          <TextInput
            id="listing-black-broken"
            label="Hạt đen, vỡ tối đa (%)"
            value={blackBrokenPercent}
            onChange={(e) => setBlackBrokenPercent(e.target.value)}
            required
            disabled={busy}
          />
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
          <TextInput
            id="listing-packaging"
            label="Quy cách đóng gói"
            value={packagingDeclaration}
            onChange={(e) => setPackagingDeclaration(e.target.value)}
            disabled={busy}
          />
          <TextInput
            id="listing-warehouse"
            label="Địa điểm kho"
            placeholder="Buôn Ma Thuột, Đắk Lắk"
            value={warehouseLocation}
            onChange={(e) => setWarehouseLocation(e.target.value)}
            disabled={busy}
          />
          <TextInput
            id="listing-avail-date"
            label="Ngày dự kiến có hàng"
            type="date"
            value={estimatedAvailabilityDate}
            onChange={(e) => setEstimatedAvailabilityDate(e.target.value)}
            disabled={busy}
          />
        </div>

        <Textarea
          id="listing-images"
          label="Đường dẫn ảnh sản phẩm (tuỳ chọn, tối đa 5 dòng)"
          rows={2}
          placeholder="https://example.com/ca-phe-1.jpg"
          value={imageUrlsText}
          onChange={(e) => setImageUrlsText(e.target.value)}
          disabled={busy}
        />
      </section>

      <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-h3 font-bold text-text-primary">
            3. Chọn lô đất nguồn gốc
          </h2>
          <Link
            to="/seller/plots"
            className="text-caption font-medium text-primary hover:underline"
          >
            Quản lý lô đất
          </Link>
        </div>

        {eligiblePlots.length === 0 ? (
          <Banner variant="warning">
            Bạn chưa có lô đất nào đã hoàn tất kiểm tra nền rừng. Hãy đăng ký lô
            đất trước khi tạo tin bán.
          </Banner>
        ) : (
          <ul className="divide-y divide-border-soft rounded-md border border-border-soft">
            {eligiblePlots.map((plot) => {
              const checked = selectedPlots.includes(plot.registryEntryId)
              return (
                <li key={plot.registryEntryId}>
                  <label className="flex cursor-pointer items-center justify-between gap-3 px-4 py-3 hover:bg-surface-muted">
                    <span className="flex items-center gap-3">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={() => togglePlot(plot.registryEntryId)}
                        disabled={busy}
                        className="size-4 accent-primary"
                      />
                      <span>
                        <span className="block text-meta font-medium text-text-primary">
                          {plot.householdLabel}
                        </span>
                        <span className="block text-caption text-text-secondary">
                          {`${PROVINCE_LABELS[plot.declaredProvince] ?? plot.declaredProvince} · ${plot.areaHectares ?? "—"} ha`}
                        </span>
                      </span>
                    </span>
                    <StatusBadge
                      variant={
                        plot.geoRiskLevel === "LOW_RISK"
                          ? "success"
                          : plot.geoRiskLevel === "HIGH_RISK"
                            ? "danger"
                            : "warning"
                      }
                    >
                      {plot.geoRiskLevel === "LOW_RISK"
                        ? "Đạt sàng lọc rừng"
                        : plot.geoRiskLevel === "HIGH_RISK"
                          ? "Rủi ro rừng cao"
                          : "Cần xác minh"}
                    </StatusBadge>
                  </label>
                </li>
              )
            })}
          </ul>
        )}
      </section>

      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
        <Button type="submit" size="lg" className="w-full sm:w-auto" disabled={busy}>
          <span>{busy ? "Đang tạo tin bán…" : "Đăng tin bán"}</span>
        </Button>
        <Button
          type="button"
          variant="outline"
          size="lg"
          className="w-full sm:w-auto"
          onClick={() => navigate("/seller/listings")}
          disabled={busy}
        >
          <span>Huỷ</span>
        </Button>
      </div>
    </form>
  )
}
