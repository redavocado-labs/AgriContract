import { useState } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import {
  plotFileContentType,
  PRODUCT_IMAGE_MAX_BYTES,
  PRODUCT_IMAGE_TYPES,
  PRODUCT_IMAGES_MAX,
  productImageErrorMessage,
} from "../api/catalog"
import { useUploadProductImage } from "../hooks/use-seller-catalog"

export interface ProductImageItem {
  url: string
  name: string
}

/** Checked before sending so a wrong file never costs an upload; the server checks the same rules again. */
function imageProblem(file: File): string {
  if (!(PRODUCT_IMAGE_TYPES as readonly string[]).includes(plotFileContentType(file)))
    return `${file.name}: chỉ nhận ảnh JPG hoặc PNG.`
  if (file.size > PRODUCT_IMAGE_MAX_BYTES)
    return `${file.name}: ảnh vượt quá 5 MB. Vui lòng chọn ảnh nhỏ hơn.`
  return ""
}

export function ProductImagesField({
  images,
  onAdd,
  onRemove,
  onUploadingChange,
  disabled,
}: {
  images: ProductImageItem[]
  onAdd: (image: ProductImageItem) => void
  onRemove: (url: string) => void
  onUploadingChange: (uploading: boolean) => void
  disabled: boolean
}) {
  const upload = useUploadProductImage()
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState("")
  const full = images.length >= PRODUCT_IMAGES_MAX
  const locked = disabled || uploading

  async function handleFiles(files: File[]) {
    if (files.length === 0) return
    const problem =
      images.length + files.length > PRODUCT_IMAGES_MAX
        ? `Mỗi sản phẩm có tối đa ${PRODUCT_IMAGES_MAX} ảnh.`
        : (files.map(imageProblem).find(Boolean) ?? "")
    setError(problem)
    if (problem) return
    setUploading(true)
    onUploadingChange(true)
    try {
      for (const file of files) {
        // one Idempotency-Key per upload attempt
        const accepted = await upload.mutateAsync({
          file,
          idempotencyKey: newIdempotencyKey(),
        })
        if (accepted.status === "FAILED") {
          setError(`${file.name}: ảnh không qua được kiểm tra an toàn.`)
          return
        }
        onAdd({ url: accepted.imageUrl, name: file.name })
      }
    } catch (failure) {
      setError(productImageErrorMessage(failure))
    } finally {
      setUploading(false)
      onUploadingChange(false)
    }
  }

  return (
    <div className="space-y-2">
      <div className="text-meta font-semibold text-text-primary">
        Ảnh sản phẩm (1–{PRODUCT_IMAGES_MAX} ảnh)
      </div>
      <p className="text-caption text-text-secondary">
        Ảnh JPG hoặc PNG, tối đa 5 MB mỗi ảnh. Ảnh đầu tiên là ảnh bìa. Ảnh mới hiển
        thị cho người mua sau khi kiểm tra an toàn xong.
      </p>
      {images.length > 0 ? (
        <ul className="space-y-2" aria-label="Ảnh đã chọn">
          {images.map((image) => (
            <li
              key={image.url}
              className="flex items-center gap-3 rounded-md border border-border px-3 py-1"
            >
              <span className="min-w-0 flex-1 truncate text-meta text-text-primary">
                {image.name}
              </span>
              <button
                type="button"
                className="min-h-11 shrink-0 px-2 text-caption text-danger underline disabled:text-text-muted"
                aria-label={`Bỏ ${image.name}`}
                onClick={() => onRemove(image.url)}
                disabled={locked}
              >
                Bỏ
              </button>
            </li>
          ))}
        </ul>
      ) : null}
      {full ? null : (
        <label className="inline-flex min-h-11 w-full cursor-pointer items-center justify-center gap-2 rounded-md border border-border-strong bg-surface px-4 text-meta font-semibold text-text-primary hover:bg-surface-muted">
          <span className="ms text-base" aria-hidden="true">
            upload_file
          </span>
          <span>{uploading ? "Đang tải lên…" : "Chọn ảnh"}</span>
          <input
            type="file"
            multiple
            accept=".jpg,.jpeg,.png,image/jpeg,image/png"
            className="sr-only"
            aria-label="Tải lên ảnh sản phẩm"
            disabled={locked}
            onChange={(e) => {
              void handleFiles(Array.from(e.target.files ?? []))
              e.target.value = ""
            }}
          />
        </label>
      )}
      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}
    </div>
  )
}
