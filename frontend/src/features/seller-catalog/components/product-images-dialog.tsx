import { useRef, useState, type FormEvent } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage, type SellerListing } from "../api/catalog"
import { useUpdateProductImages } from "../hooks/use-seller-catalog"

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
  const [urlsText, setUrlsText] = useState("")
  const [error, setError] = useState("")
  // a retry of the same change keeps its key; any other change gets a new one
  const lastAttempt = useRef<{ tag: string; key: string } | null>(null)

  const uniqueProducts = Array.from(
    new Map(listings.map((l) => [l.productId, l.productName])).entries()
  )
  const selectedProductId = productId || uniqueProducts[0]?.[0] || ""

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError("")
    const urls = urlsText
      .split("\n")
      .map((line) => line.trim())
      .filter(Boolean)
    if (!selectedProductId) {
      setError("Chọn sản phẩm cần cập nhật ảnh.")
      return
    }
    if (urls.length < 1 || urls.length > 5) {
      setError("Nhập từ 1 đến 5 đường dẫn ảnh (mỗi dòng 1 đường dẫn).")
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
      setUrlsText("")
      onOpenChange(false)
    } catch (failure) {
      setError(catalogErrorMessage(failure))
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
          Nhập từ 1 đến 5 đường dẫn ảnh hợp lệ cho sản phẩm (mỗi dòng một đường
          dẫn).
        </p>
        <SelectDropdown
          id="product-images-select"
          label="Sản phẩm"
          value={selectedProductId || null}
          onChange={(v) => setProductId(v ?? "")}
          options={uniqueProducts.map(([id, name]) => ({
            value: id,
            label: name,
          }))}
          disabled={updateImages.isPending}
        />
        <Textarea
          id="product-images-urls"
          label="Đường dẫn ảnh (1–5 ảnh)"
          required
          rows={4}
          placeholder={"https://example.com/anh-1.jpg\nhttps://example.com/anh-2.jpg"}
          value={urlsText}
          onChange={(e) => setUrlsText(e.target.value)}
          disabled={updateImages.isPending}
        />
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
            disabled={updateImages.isPending}
          >
            <span>Huỷ</span>
          </Button>
          <Button type="submit" disabled={updateImages.isPending}>
            <span>{updateImages.isPending ? "Đang lưu…" : "Lưu ảnh sản phẩm"}</span>
          </Button>
        </div>
      </form>
    </Modal>
  )
}
