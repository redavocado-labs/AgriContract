import { useState, type FormEvent } from "react"
import { useNavigate } from "react-router-dom"

import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage } from "../api/catalog"
import {
  useApprovedCategories,
  useCreateProduct,
  useCreateSellerListing,
  useMyPlots,
} from "../hooks/use-seller-catalog"
import { CreateListingPlotsSection } from "./create-listing-plots-section"
import { CreateListingPricingSection } from "./create-listing-pricing-section"
import { CreateListingQualitySection } from "./create-listing-quality-section"
import type { ProductImageItem } from "./product-images-field"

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
  const [images, setImages] = useState<ProductImageItem[]>([])
  const [uploading, setUploading] = useState(false)
  const [selectedPlots, setSelectedPlots] = useState<string[]>([])
  const [error, setError] = useState("")

  const resolvedCategoryId = categoryId || categories[0]?.categoryId || ""
  const productKey = useIdempotentKey(
    JSON.stringify([
      productName.trim(),
      resolvedCategoryId,
      images.map((image) => image.url),
      cropYear.trim(),
      harvestSeason.trim(),
    ])
  )
  const listingKey = useIdempotentKey(
    JSON.stringify([
      productName.trim(),
      offeredQuantity,
      minOrderQuantity,
      askingPrice,
      selectedPlots,
      regionText.trim(),
      coffeeType,
      moisturePercent,
      foreignMatterPercent,
      blackBrokenPercent,
      packagingDeclaration.trim(),
      warehouseLocation.trim(),
      estimatedAvailabilityDate,
    ])
  )
  const busy = createProductMutation.isPending || createListingMutation.isPending

  function togglePlot(id: string) {
    setSelectedPlots((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    )
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (busy || uploading) return
    setError("")

    const qty = Number(offeredQuantity)
    const minQty = Number(minOrderQuantity)
    const priceNum = Number(askingPrice.replace(/[.,\s]/g, ""))
    const moisture = Number(moisturePercent)
    const foreignMatter = Number(foreignMatterPercent)
    const blackBroken = Number(blackBrokenPercent)
    const yearNum = cropYear.trim() ? Number(cropYear) : undefined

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
    if (images.length === 0) {
      setError("Tải lên ít nhất 1 ảnh sản phẩm.")
      return
    }

    try {
      const product = await createProductMutation.mutateAsync({
        input: {
          name: productName.trim(),
          unit: "KG",
          categoryId: resolvedCategoryId,
          imageUrls: images.map((image) => image.url),
          cropYear: yearNum && Number.isInteger(yearNum) ? yearNum : undefined,
          harvestSeason: harvestSeason.trim() || undefined,
        },
        idempotencyKey: productKey.getKey(),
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
        idempotencyKey: listingKey.getKey(),
      })

      productKey.reset()
      listingKey.reset()
      toast.add({ title: "Đã tạo tin bán mới thành công.", type: "success" })
      navigate(`/listings/${encodeURIComponent(listing.listingId)}`)
    } catch (failure) {
      setError(catalogErrorMessage(failure))
    }
  }

  return (
    <form className="space-y-6" onSubmit={(e) => void handleSubmit(e)}>
      <CreateListingPricingSection
        productName={productName}
        onProductNameChange={setProductName}
        categories={categories}
        resolvedCategoryId={resolvedCategoryId}
        onCategoryIdChange={setCategoryId}
        offeredQuantity={offeredQuantity}
        onOfferedQuantityChange={setOfferedQuantity}
        minOrderQuantity={minOrderQuantity}
        onMinOrderQuantityChange={setMinOrderQuantity}
        askingPrice={askingPrice}
        onAskingPriceChange={setAskingPrice}
        regionText={regionText}
        onRegionTextChange={setRegionText}
        cropYear={cropYear}
        onCropYearChange={setCropYear}
        harvestSeason={harvestSeason}
        onHarvestSeasonChange={setHarvestSeason}
        busy={busy}
      />

      <CreateListingQualitySection
        coffeeType={coffeeType}
        onCoffeeTypeChange={setCoffeeType}
        moisturePercent={moisturePercent}
        onMoisturePercentChange={setMoisturePercent}
        foreignMatterPercent={foreignMatterPercent}
        onForeignMatterPercentChange={setForeignMatterPercent}
        blackBrokenPercent={blackBrokenPercent}
        onBlackBrokenPercentChange={setBlackBrokenPercent}
        packagingDeclaration={packagingDeclaration}
        onPackagingDeclarationChange={setPackagingDeclaration}
        warehouseLocation={warehouseLocation}
        onWarehouseLocationChange={setWarehouseLocation}
        estimatedAvailabilityDate={estimatedAvailabilityDate}
        onEstimatedAvailabilityDateChange={setEstimatedAvailabilityDate}
        images={images}
        onAddImage={(image) => setImages((prev) => [...prev, image])}
        onRemoveImage={(url) => setImages((prev) => prev.filter((i) => i.url !== url))}
        onUploadingChange={setUploading}
        busy={busy}
      />

      <CreateListingPlotsSection
        eligiblePlots={eligiblePlots}
        selectedPlots={selectedPlots}
        onTogglePlot={togglePlot}
        busy={busy}
      />

      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
        <Button type="submit" size="lg" className="w-full sm:w-auto" disabled={busy || uploading}>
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
