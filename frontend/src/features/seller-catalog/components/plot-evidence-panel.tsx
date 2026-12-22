import { useState } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { useToast } from "@/shared/ui/toast"
import {
  CADASTRAL_EXTRACT_TYPES,
  catalogErrorMessage,
  FIELD_PHOTO_TYPES,
  PLOT_FILE_MAX_BYTES,
  plotFileContentType,
  type PlotRegistryItem,
} from "../api/catalog"
import {
  useSubmitFieldPhoto,
  useUploadCadastralExtract,
} from "../hooks/use-seller-catalog"
import {
  cadastralExtractStatusMeta,
  canSubmitFieldPhoto,
  fieldPhotoLabel,
} from "../lib/plot-labels"

const bannerVariant = { info: "info", success: "success", danger: "danger" } as const

/** Checked before sending so a wrong file never costs an upload; the server checks the same rules again. */
function fileProblem(file: File, types: readonly string[], typeMessage: string): string {
  if (!types.includes(plotFileContentType(file))) return typeMessage
  if (file.size > PLOT_FILE_MAX_BYTES) return "Tệp vượt quá 10 MB. Vui lòng chọn tệp nhỏ hơn."
  return ""
}

export function PlotEvidencePanel({ plot }: { plot: PlotRegistryItem }) {
  const toast = useToast()
  const uploadCadastral = useUploadCadastralExtract()
  const uploadPhoto = useSubmitFieldPhoto()
  const [cadastralError, setCadastralError] = useState("")
  const [photoError, setPhotoError] = useState("")
  const extract = plot.cadastralExtractStatus
    ? cadastralExtractStatusMeta[plot.cadastralExtractStatus]
    : null
  const photoAllowed = canSubmitFieldPhoto(plot)
  const photoVerified = fieldPhotoLabel(plot)

  async function handleCadastralFile(file: File | undefined) {
    if (!file) return
    const problem = fileProblem(file, CADASTRAL_EXTRACT_TYPES, "Chỉ nhận tệp JPG, PNG hoặc PDF.")
    setCadastralError(problem)
    if (problem) return
    try {
      // one Idempotency-Key per upload attempt
      await uploadCadastral.mutateAsync({
        registryEntryId: plot.registryEntryId,
        file,
        idempotencyKey: newIdempotencyKey(),
      })
      toast.add({ title: "Đã nộp trích lục địa chính, tệp đang được kiểm tra.", type: "success" })
    } catch (error) {
      setCadastralError(catalogErrorMessage(error))
    }
  }

  async function handleFieldPhoto(file: File | undefined) {
    if (!file) return
    const problem = fileProblem(file, FIELD_PHOTO_TYPES, "Chỉ nhận ảnh JPEG chụp bằng máy ảnh.")
    setPhotoError(problem)
    if (problem) return
    try {
      await uploadPhoto.mutateAsync({
        registryEntryId: plot.registryEntryId,
        file,
        idempotencyKey: newIdempotencyKey(),
      })
      toast.add({ title: "Ảnh chụp trong lô đất, đang chờ kiểm tra tệp.", type: "success" })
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
          Bổ sung trích lục địa chính (JPG, PNG, PDF tối đa 10 MB). Lô có rủi ro rừng cao
          hoặc chưa kết luận được gửi ảnh chụp tại vườn để đánh giá lại.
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
          {extract ? (
            <Banner variant={bannerVariant[extract.variant]}>{extract.message}</Banner>
          ) : null}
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
              aria-label="Tải lên trích lục địa chính"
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
            Ảnh chụp tại vườn
          </div>
          {photoVerified ? (
            <Banner variant="success">{photoVerified}</Banner>
          ) : null}
          {photoAllowed ? (
            <>
              <p className="text-caption text-text-secondary">
                Chụp bằng máy ảnh ngay trong lô đất, bật định vị để ảnh có toạ độ GPS.
                Ảnh chụp quá 7 ngày không được nhận.
              </p>
              <label className="inline-flex cursor-pointer items-center gap-2 rounded-sm border border-border bg-surface px-3 py-2 text-caption font-medium text-text-primary hover:bg-surface-muted">
                <span className="ms text-base" aria-hidden="true">
                  photo_camera
                </span>
                <span>
                  {uploadPhoto.isPending ? "Đang xác minh…" : "Chụp ảnh tại vườn"}
                </span>
                <input
                  type="file"
                  accept="image/jpeg"
                  capture="environment"
                  className="sr-only"
                  aria-label="Chụp ảnh tại vườn"
                  disabled={uploadPhoto.isPending}
                  onChange={(e) => {
                    void handleFieldPhoto(e.target.files?.[0])
                    e.target.value = ""
                  }}
                />
              </label>
            </>
          ) : (
            <p className="text-caption text-text-secondary">
              Chỉ lô có rủi ro rừng cao hoặc chưa kết luận mới cần ảnh chụp tại vườn.
            </p>
          )}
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
