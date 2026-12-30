import { useRef, useState, type FormEvent } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { useToast } from "@/shared/ui/toast"
import {
  catalogErrorMessage,
  productImageErrorMessage,
  type SellerListing,
} from "../api/catalog"
import { useProduct, useUpdateProductImages } from "../hooks/use-seller-catalog"
import { ProductImagesField, type ProductImageItem } from "./product-images-field"

export function ProductImagesDialog({
  open,
  onOpenChange,
  listings,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  listings: SellerListing[]
}) {
  const toast = useToast()
  const updateImages = useUpdateProductImages()
  const [productId, setProductId] = useState(listings[0]?.productId ?? "")
  // null until the seller changes something: the product's current images, which may be kept as they are
  const [edited, setEdited] = useState<ProductImageItem[] | null>(null)
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState("")
  // a retry of the same change keeps its key; any other change gets a new one
  const lastAttempt = useRef<{ tag: string; key: string } | null>(null)

  const uniqueProducts = Array.from(
    new Map(listings.map((l) => [l.productId, l.productName])).entries()
  )
  const selectedProductId = productId || uniqueProducts[0]?.[0] || ""

  const product = useProduct(selectedProductId, open)
  const current = (product.data?.images ?? []).map((url, index) => ({
    url,
    name: `Ảnh hiện tại ${index + 1}`,
  }))
  const images = edited ?? current
  const busy = updateImages.isPending || uploading

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError("")
    const urls = images.map((image) => image.url)
    if (!selectedProductId) {
      setError("Chọn sản phẩm cần cập nhật ảnh.")
      return
    }
    if (urls.length < 1) {
      setError("Sản phẩm cần ít nhất 1 ảnh.")
      return
    }
    const tag = JSON.stringify([selectedProductId, urls])
    if (lastAttempt.current?.tag !== tag) {
      lastAttempt.current = { tag, key: newIdempotencyKey() }
    }
    try {
      await updateImages.mutateAsync({
        productId: selectedProductId,
        imageUrls: urls,
        idempotencyKey: lastAttempt.current.key,
      })
      lastAttempt.current = null
      toast.add({ title: "Đã cập nhật ảnh sản phẩm.", type: "success" })
      setEdited(null)
      onOpenChange(false)
    } catch (failure) {
      setError(productImageErrorMessage(failure))
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={onOpenChange}
      title="Cập nhật ảnh sản phẩm"
    >
      <form className="space-y-4" onSubmit={(e) => void handleSubmit(e)}>
        <p className="text-caption text-text-secondary">
          Giữ, bỏ hoặc tải thêm ảnh cho sản phẩm, rồi bấm lưu.
        </p>
        <SelectDropdown
          id="product-images-select"
          label="Sản phẩm"
          value={selectedProductId || null}
          onChange={(v) => {
            setProductId(v ?? "")
            setEdited(null)
            setError("")
          }}
          options={uniqueProducts.map(([id, name]) => ({
            value: id,
            label: name,
          }))}
          disabled={busy}
        />
        {product.isError ? (
          <Banner variant="danger" role="alert">
            {catalogErrorMessage(product.error)}
          </Banner>
        ) : (
          <ProductImagesField
            key={selectedProductId}
            images={images}
            onAdd={(image) => setEdited((prev) => [...(prev ?? current), image])}
            onRemove={(url) =>
              setEdited((prev) => (prev ?? current).filter((i) => i.url !== url))
            }
            onUploadingChange={setUploading}
            disabled={updateImages.isPending || !product.data}
          />
        )}
        {error ? (
          <Banner variant="danger" role="alert">
            {error}
          </Banner>
        ) : null}
        <div className="flex justify-end gap-2">
          <Button
            type="button"
            variant="outline"
            onClick={() => onOpenChange(false)}
            disabled={busy}
          >
            <span>Huỷ</span>
          </Button>
          <Button type="submit" disabled={busy || !product.data}>
            <span>{updateImages.isPending ? "Đang lưu…" : "Lưu ảnh sản phẩm"}</span>
          </Button>
        </div>
      </form>
    </Modal>
  )
}
