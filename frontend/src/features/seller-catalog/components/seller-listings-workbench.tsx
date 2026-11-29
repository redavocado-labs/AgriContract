import { useRef, useState } from "react"
import { Link } from "react-router-dom"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { EmptyState } from "@/shared/ui/empty-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  catalogErrorMessage,
  type CategoryResponse,
  type ProductResponse,
  type SellerListing,
} from "../api/catalog"
import {
  useApprovedCategories,
  useCreateProduct,
  useCreateSellerListing,
  useMyPlots,
  useProposeCategory,
  useSellerListings,
  useUpdateSellerListing,
} from "../hooks/use-seller-catalog"

const listingStatusMeta: Record<
  SellerListing["status"],
  { label: string; variant: "success" | "warning" | "neutral" | "danger" }
> = {
  AVAILABLE: { label: "Đang mở bán", variant: "success" },
  PARTIALLY_COMMITTED: { label: "Đã giữ một phần", variant: "warning" },
  PAUSED: { label: "Tạm dừng", variant: "neutral" },
  DRAFT: { label: "Bản nháp", variant: "neutral" },
  CLOSED: { label: "Đã đóng", variant: "danger" },
}

export function SellerListingsWorkbench() {
  const toast = useToast()
  const [page, setPage] = useState(0)
  const listings = useSellerListings(page)
  const categories = useApprovedCategories()
  const plots = useMyPlots(0)
  const proposeCat = useProposeCategory()
  const createProd = useCreateProduct()
  const createList = useCreateSellerListing()
  const updateList = useUpdateSellerListing()

  const [proposedCategories, setProposedCategories] = useState<CategoryResponse[]>([])
  const [catName, setCatName] = useState("")
  const [catError, setCatError] = useState("")

  const [createdProducts, setCreatedProducts] = useState<ProductResponse[]>([])
  const [prodName, setProdName] = useState("")
  const [prodUnit, setProdUnit] = useState("KG")
  const [prodCategoryId, setProdCategoryId] = useState("")
  const [prodImageUrl, setProdImageUrl] = useState("https://example.com/coffee.jpg")
  const [prodCropYear, setProdCropYear] = useState("2026")
  const [prodSeason, setProdSeason] = useState("Vụ mùa 2025-2026")
  const [prodCerts, setProdCerts] = useState("EUDR, 4C")
  const [prodError, setProdError] = useState("")

  const [editingId, setEditingId] = useState<string | null>(null)
  const [productId, setProductId] = useState("")
  const [productName, setProductName] = useState("")
  const [offeredQty, setOfferedQty] = useState("")
  const [minQty, setMinQty] = useState("")
  const [unitPrice, setUnitPrice] = useState("")
  const [regionText, setRegionText] = useState("Đắk Lắk")
  const [coffeeType, setCoffeeType] = useState<"ROBUSTA" | "ARABICA">("ROBUSTA")
  const [moisture, setMoisture] = useState("12.5")
  const [foreignMatter, setForeignMatter] = useState("0.5")
  const [blackBroken, setBlackBroken] = useState("2.0")
  const [packaging, setPackaging] = useState("Bao đay 60 kg")
  const [warehouse, setWarehouse] = useState("Kho Buôn Ma Thuột")
  const [availableDate, setAvailableDate] = useState("")
  const [selectedPlots, setSelectedPlots] = useState<string[]>([])
  const [listingError, setListingError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  const knownProducts = [
    ...createdProducts.map((p) => ({ value: p.productId, label: `${p.name} (vừa tạo)` })),
    ...(listings.data?.content ?? [])
      .filter((l) => !createdProducts.some((p) => p.productId === l.productId))
      .reduce<{ value: string; label: string }[]>((acc, item) => {
        if (!acc.some((x) => x.value === item.productId)) {
          acc.push({ value: item.productId, label: `${item.productName} (${item.productId.slice(0, 8)})` })
        }
        return acc
      }, []),
  ]

  async function handleProposeCategory(event: React.FormEvent) {
    event.preventDefault()
    setCatError("")
    if (!catName.trim()) {
      setCatError("Vui lòng nhập tên ngành hàng cần đề xuất.")
      return
    }
    try {
      const created = await proposeCat.mutateAsync(catName)
      setProposedCategories((prev) => [created, ...prev])
      setCatName("")
      toast.add({ title: `Đã gửi đề xuất ngành hàng "${created.name}"`, type: "success" })
    } catch (failure) {
      setCatError(catalogErrorMessage(failure))
    }
  }

  async function handleCreateProduct(event: React.FormEvent) {
    event.preventDefault()
    setProdError("")
    const chosenCat = prodCategoryId || categories.data?.[0]?.categoryId || ""
    if (!chosenCat) {
      setProdError("Chưa có ngành hàng đã duyệt nào để chọn.")
      return
    }
    const urls = prodImageUrl
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean)
    if (!prodName.trim() || urls.length === 0) {
      setProdError("Vui lòng nhập tên sản phẩm và ít nhất 1 URL ảnh.")
      return
    }
    try {
      const created = await createProd.mutateAsync({
        name: prodName,
        unit: prodUnit,
        categoryId: chosenCat,
        imageUrls: urls.slice(0, 5),
        cropYear: prodCropYear ? Number(prodCropYear) : undefined,
        harvestSeason: prodSeason,
        certifications: prodCerts
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean),
      })
      setCreatedProducts((prev) => [created, ...prev])
      setProductId(created.productId)
      setProductName(created.name)
      toast.add({
        title: `Đã tạo sản phẩm "${created.name}" — sẵn sàng tạo nguồn hàng`,
        type: "success",
      })
    } catch (failure) {
      setProdError(catalogErrorMessage(failure))
    }
  }

  function startEdit(listing: SellerListing) {
    setEditingId(listing.listingId)
    setProductId(listing.productId)
    setProductName(listing.productName)
    setOfferedQty(String(listing.offeredQuantity))
    setMinQty(String(listing.minOrderQuantity))
    setUnitPrice(listing.askingUnitPrice)
    setRegionText(listing.regionText ?? "")
    if (listing.declaredQualitySpec) {
      setCoffeeType(listing.declaredQualitySpec.type)
      setMoisture(String(listing.declaredQualitySpec.moisturePercent))
      setForeignMatter(String(listing.declaredQualitySpec.foreignMatterPercent))
      setBlackBroken(String(listing.declaredQualitySpec.blackBrokenBeansPercent))
    }
    setPackaging(listing.packagingDeclaration ?? "")
    setWarehouse(listing.warehouseLocation ?? "")
    setAvailableDate(listing.estimatedAvailabilityDate ?? "")
    setSelectedPlots(listing.registryEntryIds)
    setListingError("")
    keyRef.current = undefined
  }

  async function handleSaveListing(event: React.FormEvent) {
    event.preventDefault()
    setListingError("")
    const qty = Number(offeredQty)
    const min = Number(minQty)
    const priceNum = Number(unitPrice)
    if (!productId.trim() || !productName.trim()) {
      setListingError("Vui lòng chọn hoặc tạo sản phẩm trước khi đăng nguồn hàng.")
      return
    }
    if (!Number.isFinite(qty) || qty <= 0 || !Number.isFinite(min) || min <= 0 || min > qty) {
      setListingError("Sản lượng chào bán và tối thiểu mỗi đơn phải > 0, và tối thiểu <= chào bán.")
      return
    }
    if (!Number.isFinite(priceNum) || priceNum <= 0) {
      setListingError("Đơn giá chào bán phải lớn hơn 0.")
      return
    }
    if (selectedPlots.length === 0) {
      setListingError("Vui lòng chọn ít nhất 1 lô đất đã kiểm tra nền rừng.")
      return
    }
    const formattedPrice = priceNum.toFixed(2)
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    const payload = {
      productId,
      productName,
      offeredQuantity: qty,
      minOrderQuantity: min,
      askingUnitPrice: formattedPrice,
      registryEntryIds: selectedPlots,
      regionText,
      declaredQualitySpec: {
        commodity: "COFFEE" as const,
        type: coffeeType,
        moisturePercent: Number(moisture),
        foreignMatterPercent: Number(foreignMatter),
        blackBrokenBeansPercent: Number(blackBroken),
      },
      packagingDeclaration: packaging,
      warehouseLocation: warehouse,
      estimatedAvailabilityDate: availableDate || undefined,
    }

    try {
      if (editingId) {
        await updateList.mutateAsync({
          listingId: editingId,
          input: payload,
          idempotencyKey: keyRef.current,
        })
        toast.add({ title: "Đã cập nhật nguồn hàng", type: "success" })
        setEditingId(null)
      } else {
        await createList.mutateAsync({
          input: payload,
          idempotencyKey: keyRef.current,
        })
        toast.add({ title: "Đã tạo nguồn hàng mới", type: "success" })
      }
      keyRef.current = undefined
    } catch (failure) {
      keyRef.current = undefined
      setListingError(catalogErrorMessage(failure))
    }
  }

  const eligiblePlots = plots.data?.content ?? []

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-2">
        <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
          <h2 className="text-base font-medium">1. Đề xuất & chọn ngành hàng</h2>
          <form
            className="flex flex-wrap items-end gap-3"
            onSubmit={(event) => void handleProposeCategory(event)}
          >
            <TextInput
              id="cat-propose-name"
              label="Đề xuất ngành hàng mới"
              placeholder="Ví dụ: Cà phê Đặc sản Robusta"
              value={catName}
              onChange={(event) => setCatName(event.target.value)}
              containerClassName="min-w-0 flex-1"
            />
            <Button type="submit" variant="outline" disabled={proposeCat.isPending}>
              {proposeCat.isPending ? "Đang gửi…" : "Đề xuất"}
            </Button>
          </form>
          {catError && <Banner variant="danger">{catError}</Banner>}
          {proposedCategories.length > 0 && (
            <div className="space-y-2">
              {proposedCategories.map((cat) => (
                <div
                  key={cat.categoryId}
                  className="rounded-sm border border-border bg-page-bg px-3 py-2 text-xs"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-medium text-text-primary">{cat.name}</span>
                    <StatusBadge
                      variant={
                        cat.status === "APPROVED"
                          ? "success"
                          : cat.status === "REJECTED"
                            ? "danger"
                            : "warning"
                      }
                    >
                      {cat.status === "APPROVED"
                        ? "Đã duyệt"
                        : cat.status === "REJECTED"
                          ? "Bị từ chối"
                          : "Chờ Operator duyệt"}
                    </StatusBadge>
                  </div>
                  {cat.status === "REJECTED" && cat.rejectionReason && (
                    <p className="mt-1 text-danger">
                      Lý do từ chối: {cat.rejectionReason}
                    </p>
                  )}
                </div>
              ))}
            </div>
          )}
        </section>

        <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
          <h2 className="text-base font-medium">2. Tạo sản phẩm</h2>
          <form className="space-y-3" onSubmit={(event) => void handleCreateProduct(event)}>
            <div className="grid gap-3 sm:grid-cols-2">
              <TextInput
                id="prod-name"
                label="Tên sản phẩm"
                required
                placeholder="Cà phê nhân Robusta S18"
                value={prodName}
                onChange={(event) => setProdName(event.target.value)}
              />
              <SelectDropdown
                id="prod-category"
                label="Ngành hàng đã duyệt"
                required
                options={(categories.data ?? []).map((c) => ({
                  value: c.categoryId,
                  label: c.name,
                }))}
                value={prodCategoryId || categories.data?.[0]?.categoryId || null}
                onChange={(val) => setProdCategoryId(val ?? "")}
              />
              <TextInput
                id="prod-unit"
                label="Đơn vị tính"
                value={prodUnit}
                onChange={(event) => setProdUnit(event.target.value)}
              />
              <TextInput
                id="prod-year"
                label="Niên vụ"
                value={prodCropYear}
                onChange={(event) => setProdCropYear(event.target.value)}
              />
              <TextInput
                id="prod-season"
                label="Mùa thu hoạch"
                value={prodSeason}
                onChange={(event) => setProdSeason(event.target.value)}
              />
              <TextInput
                id="prod-certs"
                label="Chứng nhận (cách dấu phẩy)"
                value={prodCerts}
                onChange={(event) => setProdCerts(event.target.value)}
              />
            </div>
            <TextInput
              id="prod-images"
              label="URL hình ảnh (1–5 link, cách nhau bằng dấu phẩy)"
              required
              value={prodImageUrl}
              onChange={(event) => setProdImageUrl(event.target.value)}
            />
            {prodError && <Banner variant="danger">{prodError}</Banner>}
            <Button type="submit" disabled={createProd.isPending}>
              {createProd.isPending ? "Đang tạo…" : "Tạo sản phẩm"}
            </Button>
          </form>
        </section>
      </div>

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg">
            {editingId ? "Cập nhật nguồn hàng" : "3. Tạo nguồn hàng (Listing)"}
          </h2>
          {editingId && (
            <Button
              type="button"
              variant="outline"
              onClick={() => setEditingId(null)}
            >
              Huỷ sửa, tạo mới
            </Button>
          )}
        </div>

        <Banner variant="info">
          Nếu bạn đã tạo sản phẩm ở phiên trước, chọn từ danh sách hoặc nhập trực tiếp mã sản phẩm (API hiện chưa có endpoint liệt kê danh sách sản phẩm riêng).
        </Banner>

        <form className="space-y-4" onSubmit={(event) => void handleSaveListing(event)}>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {knownProducts.length > 0 && (
              <SelectDropdown
                id="listing-known-product"
                label="Chọn nhanh sản phẩm"
                options={knownProducts}
                value={knownProducts.some((p) => p.value === productId) ? productId : null}
                onChange={(val) => {
                  if (!val) return
                  setProductId(val)
                  const match = createdProducts.find((p) => p.productId === val)
                  if (match) setProductName(match.name)
                }}
              />
            )}
            <TextInput
              id="listing-product-id"
              label="Mã sản phẩm (productId)"
              required
              value={productId}
              onChange={(event) => setProductId(event.target.value)}
            />
            <TextInput
              id="listing-product-name"
              label="Tên hiển thị nguồn hàng"
              required
              value={productName}
              onChange={(event) => setProductName(event.target.value)}
            />
            <TextInput
              id="listing-qty"
              label="Tổng khối lượng chào bán"
              unit="kg"
              required
              value={offeredQty}
              onChange={(event) => setOfferedQty(event.target.value)}
            />
            <TextInput
              id="listing-min"
              label="Khối lượng tối thiểu / đơn"
              unit="kg"
              required
              value={minQty}
              onChange={(event) => setMinQty(event.target.value)}
            />
            <TextInput
              id="listing-price"
              label="Đơn giá chào bán"
              unit="₫/kg"
              required
              placeholder="65000.00"
              value={unitPrice}
              onChange={(event) => setUnitPrice(event.target.value)}
            />
            <TextInput
              id="listing-region"
              label="Vùng trồng"
              required
              value={regionText}
              onChange={(event) => setRegionText(event.target.value)}
            />
            <SelectDropdown
              id="listing-coffee-type"
              label="Loại cà phê"
              options={[
                { value: "ROBUSTA", label: "Robusta" },
                { value: "ARABICA", label: "Arabica" },
              ]}
              value={coffeeType}
              onChange={(val) =>
                setCoffeeType(val === "ARABICA" ? "ARABICA" : "ROBUSTA")
              }
            />
            <TextInput
              id="listing-moisture"
              label="Độ ẩm tối đa"
              unit="%"
              required
              value={moisture}
              onChange={(event) => setMoisture(event.target.value)}
            />
            <TextInput
              id="listing-foreign"
              label="Tạp chất tối đa"
              unit="%"
              required
              value={foreignMatter}
              onChange={(event) => setForeignMatter(event.target.value)}
            />
            <TextInput
              id="listing-broken"
              label="Hạt đen / vỡ tối đa"
              unit="%"
              required
              value={blackBroken}
              onChange={(event) => setBlackBroken(event.target.value)}
            />
            <TextInput
              id="listing-packaging"
              label="Quy cách đóng gói"
              value={packaging}
              onChange={(event) => setPackaging(event.target.value)}
            />
            <TextInput
              id="listing-warehouse"
              label="Kho giao hàng"
              value={warehouse}
              onChange={(event) => setWarehouse(event.target.value)}
            />
            <TextInput
              id="listing-date"
              type="date"
              label="Ngày dự kiến sẵn hàng"
              value={availableDate}
              onChange={(event) => setAvailableDate(event.target.value)}
            />
          </div>

          <div className="space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-[13px] font-medium text-text-primary">
                Lô đất nguồn gốc <span className="text-danger">*</span>
              </span>
              <Link className="text-xs text-primary underline" to="/seller/plots">
                Quản lý / nhập thêm lô đất
              </Link>
            </div>
            {eligiblePlots.length === 0 ? (
              <Banner variant="warning">
                Chưa có lô đất nào. Hãy nhập lô đất từ KML hoặc ghim GPS trước.
              </Banner>
            ) : (
              <div className="grid gap-2 sm:grid-cols-2">
                {eligiblePlots.map((plot) => {
                  const checked = selectedPlots.includes(plot.registryEntryId)
                  const pending = plot.geoVerificationStatus === "PENDING"
                  return (
                    <div
                      key={plot.registryEntryId}
                      className="rounded-sm border border-border bg-page-bg px-3 py-2 text-xs"
                    >
                      <Checkbox
                        checked={checked}
                        disabled={pending}
                        onCheckedChange={(next) => {
                          setSelectedPlots((prev) =>
                            next
                              ? [...prev, plot.registryEntryId]
                              : prev.filter((id) => id !== plot.registryEntryId)
                          )
                        }}
                        label={
                          <span>
                            {plot.householdLabel} (
                            {pending ? "Chờ kiểm tra rừng" : plot.geoVerificationStatus}
                            )
                          </span>
                        }
                      />
                    </div>
                  )
                })}
              </div>
            )}
          </div>

          {listingError && (
            <Banner role="alert" variant="danger">
              {listingError}
            </Banner>
          )}

          <Button
            type="submit"
            disabled={createList.isPending || updateList.isPending}
          >
            {editingId
              ? updateList.isPending
                ? "Đang lưu…"
                : "Lưu cập nhật nguồn hàng"
              : createList.isPending
                ? "Đang đăng…"
                : "Đăng nguồn hàng"}
          </Button>
        </form>
      </section>

      <section
        aria-label="Danh sách nguồn hàng của tôi"
        className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5"
      >
        <h2 className="text-lg">Nguồn hàng đã đăng</h2>
        {listings.isPending ? (
          <Skeleton className="h-20 w-full" />
        ) : listings.isError ? (
          <Banner
            variant="danger"
            actionLabel="Thử lại"
            onAction={() => void listings.refetch()}
          >
            {catalogErrorMessage(listings.error)}
          </Banner>
        ) : !listings.data?.content.length ? (
          <EmptyState
            title="Chưa có nguồn hàng nào"
            description="Tạo sản phẩm và đăng nguồn hàng phía trên để người mua gửi đề nghị hợp đồng."
          />
        ) : (
          <div className="space-y-3">
            {listings.data.content.map((item) => {
              const meta = listingStatusMeta[item.status]
              return (
                <article
                  key={item.listingId}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-sm border border-border bg-page-bg p-3 text-sm"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-medium text-text-primary">
                        {item.productName}
                      </span>
                      <StatusBadge variant={meta.variant}>
                        {meta.label}
                      </StatusBadge>
                    </div>
                    <p className="text-xs text-text-secondary">
                      Còn{" "}
                      {(item.quantityAvailable ?? item.offeredQuantity).toLocaleString(
                        "vi-VN"
                      )}{" "}
                      / {item.offeredQuantity.toLocaleString("vi-VN")} kg ·{" "}
                      <MoneyDisplay
                        amount={item.askingUnitPrice}
                        className="text-xs font-medium"
                      />
                      /kg · {item.registryEntryIds.length} lô đất
                    </p>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    <Link
                      className="rounded-sm border border-border px-3 py-1.5 text-xs text-text-primary hover:bg-surface-muted"
                      to={`/listings/${item.listingId}`}
                    >
                      Xem công khai
                    </Link>
                    <Button
                      type="button"
                      variant="outline"
                      onClick={() => startEdit(item)}
                    >
                      Sửa / Đăng lại
                    </Button>
                  </div>
                </article>
              )
            })}
            {listings.data.totalPages > 1 && (
              <Pagination
                page={page + 1}
                totalPages={listings.data.totalPages}
                onPageChange={(next) => setPage(next - 1)}
              />
            )}
          </div>
        )}
      </section>
    </div>
  )
}
