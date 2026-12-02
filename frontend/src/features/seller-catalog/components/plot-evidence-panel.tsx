import { useState } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage, type PlotRegistryItem } from "../api/catalog"
import {
  useSubmitFieldPhoto,
  useUploadCadastralExtract,
} from "../hooks/use-seller-catalog"

export function PlotEvidencePanel({ plot }: { plot: PlotRegistryItem }) {
  const toast = useToast()
  const uploadCadastral = useUploadCadastralExtract()
  const uploadPhoto = useSubmitFieldPhoto()
  const [cadastralError, setCadastralError] = useState("")
  const [photoError, setPhotoError] = useState("")

  async function handleCadastralFile(file: File | undefined) {
    if (!file) return
    setCadastralError("")
    try {
      await uploadCadastral.mutateAsync({
        registryEntryId: plot.registryEntryId,
        file,
        idempotencyKey: newIdempotencyKey(),
      })
      toast.add({ title: "Đã nộp trích lục địa chính.", type: "success" })
    } catch (error) {
      setCadastralError(catalogErrorMessage(error))
    }
  }

  async function handleFieldPhoto(file: File | undefined) {
    if (!file) return
    setPhotoError("")
    try {
      await uploadPhoto.mutateAsync({
        registryEntryId: plot.registryEntryId,
        file,
        idempotencyKey: newIdempotencyKey(),
      })
      toast.add({ title: "Đã nộp ảnh thực địa thành công.", type: "success" })
    } catch (error) {
      setPhotoError(catalogErrorMessage(error))
    }
  }

  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <div className="space-y-1">
        <h2 className="text-h2 font-bold text-text-primary">
          Hồ sơ lớp 3 · Địa chính & ảnh thực địa
        </h2>
        <p className="text-caption text-text-secondary">
          Bổ sung trích lục địa chính (JPG, PNG, PDF tối đa 10 MB) và ảnh chụp
          thực địa JPEG có toạ độ GPS (EXIF) tại lô đất.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <div className="space-y-2 rounded-md border border-border-soft bg-surface-muted p-4">
          <div className="text-meta font-semibold text-text-primary">
            Trích lục địa chính
          </div>
          <p className="text-caption text-text-secondary">
            Chấp nhận tệp JPG, PNG hoặc PDF (≤ 10 MB).
          </p>
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-sm border border-border bg-surface px-3 py-2 text-caption font-medium text-text-primary hover:bg-surface-muted">
            <span className="ms text-base" aria-hidden="true">
              upload_file
            </span>
            <span>
              {uploadCadastral.isPending ? "Đang tải lên…" : "Chọn tệp trích lục"}
            </span>
            <input
              type="file"
              accept=".jpg,.jpeg,.png,.pdf,image/jpeg,image/png,application/pdf"
              className="sr-only"
              disabled={uploadCadastral.isPending}
              onChange={(e) => {
                void handleCadastralFile(e.target.files?.[0])
                e.target.value = ""
              }}
            />
          </label>
          {cadastralError ? (
            <Banner variant="danger" role="alert">
              {cadastralError}
            </Banner>
          ) : null}
        </div>

        <div className="space-y-2 rounded-md border border-border-soft bg-surface-muted p-4">
          <div className="text-meta font-semibold text-text-primary">
            Ảnh thực địa (GPS EXIF)
          </div>
          <p className="text-caption text-text-secondary">
            Ảnh JPEG chụp trực tiếp tại vườn, giữ nguyên dữ liệu vị trí EXIF.
          </p>
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-sm border border-border bg-surface px-3 py-2 text-caption font-medium text-text-primary hover:bg-surface-muted">
            <span className="ms text-base" aria-hidden="true">
              photo_camera
            </span>
            <span>
              {uploadPhoto.isPending ? "Đang xác minh…" : "Chọn ảnh thực địa"}
            </span>
            <input
              type="file"
              accept=".jpg,.jpeg,image/jpeg"
              className="sr-only"
              disabled={uploadPhoto.isPending}
              onChange={(e) => {
                void handleFieldPhoto(e.target.files?.[0])
                e.target.value = ""
              }}
            />
          </label>
          {photoError ? (
            <Banner variant="warning" role="alert">
              {photoError}
            </Banner>
          ) : null}
        </div>
      </div>
    </section>
  )
}
