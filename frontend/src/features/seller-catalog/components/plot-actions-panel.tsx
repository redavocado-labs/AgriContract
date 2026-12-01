import { useState, type FormEvent } from "react"
import { useNavigate } from "react-router-dom"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage, type PlotRegistryItem } from "../api/catalog"
import {
  useDeletePlot,
  useSubmitFieldPhoto,
  useUpdatePlotWithKml,
  useUpdatePlotWithPin,
  useUploadCadastralExtract,
} from "../hooks/use-seller-catalog"
import { PROVINCES, type ProvinceCode } from "../lib/provinces"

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

export function PlotEditPanel({
  plot,
  disabled,
  onClose,
}: {
  plot: PlotRegistryItem
  disabled: boolean
  onClose: () => void
}) {
  const toast = useToast()
  const navigate = useNavigate()
  const updatePin = useUpdatePlotWithPin()
  const updateKml = useUpdatePlotWithKml()
  const removePlot = useDeletePlot()

  const [mode, setMode] = useState<"pin" | "kml">("pin")
  const [province, setProvince] = useState<ProvinceCode>(
    (plot.declaredProvince as ProvinceCode) || "DAK_LAK"
  )
  const [latitude, setLatitude] = useState("")
  const [longitude, setLongitude] = useState("")
  const [areaHectares, setAreaHectares] = useState(
    plot.areaHectares !== null ? String(plot.areaHectares) : ""
  )
  const [kmlFile, setKmlFile] = useState<File | null>(null)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [error, setError] = useState("")

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError("")
    try {
      if (mode === "pin") {
        const lat = Number(latitude)
        const lng = Number(longitude)
        const area = Number(areaHectares)
        if (!Number.isFinite(lat) || !Number.isFinite(lng) || area <= 0) {
          setError("Nhập vĩ độ, kinh độ và diện tích (> 0 ha) hợp lệ.")
          return
        }
        await updatePin.mutateAsync({
          registryEntryId: plot.registryEntryId,
          input: {
            householdLabel: plot.householdLabel,
            latitude: lat,
            longitude: lng,
            areaHectares: area,
            declaredProvince: province,
          },
          idempotencyKey: newIdempotencyKey(),
        })
      } else {
        if (!kmlFile) {
          setError("Chọn tệp KML chứa đúng 1 lô đất khớp tên hộ.")
          return
        }
        const kmlContent = await kmlFile.text()
        await updateKml.mutateAsync({
          registryEntryId: plot.registryEntryId,
          declaredProvince: province,
          kmlContent,
          idempotencyKey: newIdempotencyKey(),
        })
      }
      toast.add({ title: "Đã cập nhật thông tin lô đất.", type: "success" })
      onClose()
    } catch (failure) {
      setError(catalogErrorMessage(failure))
    }
  }

  async function handleDelete() {
    setError("")
    try {
      await removePlot.mutateAsync(plot.registryEntryId)
      toast.add({ title: "Đã xoá lô đất.", type: "success" })
      navigate("/seller/plots", { replace: true })
    } catch (failure) {
      setError(catalogErrorMessage(failure))
    }
  }

  const busy = updatePin.isPending || updateKml.isPending || removePlot.isPending

  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-h2 font-bold text-text-primary">Cập nhật lô đất</h2>
        <SegmentedControl
          aria-label="Cách cập nhật lô đất"
          value={mode}
          onChange={(v) => setMode(v as "pin" | "kml")}
          options={[
            { key: "pin", label: "Ghim GPS" },
            { key: "kml", label: "Tệp KML" },
          ]}
        />
      </div>

      <form className="space-y-4" onSubmit={(e) => void handleSubmit(e)}>
        <SelectDropdown
          id="edit-plot-province"
          label="Tỉnh / thành phố"
          value={province}
          onChange={(v) => {
            if (v) setProvince(v as ProvinceCode)
          }}
          options={PROVINCES.map((p) => ({ value: p.value, label: p.label }))}
          disabled={disabled || busy}
        />

        {mode === "pin" ? (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <TextInput
              id="edit-plot-lat"
              label="Vĩ độ (Latitude)"
              placeholder="12.6667"
              value={latitude}
              onChange={(e) => setLatitude(e.target.value)}
              required
              disabled={disabled || busy}
            />
            <TextInput
              id="edit-plot-lng"
              label="Kinh độ (Longitude)"
              placeholder="108.0500"
              value={longitude}
              onChange={(e) => setLongitude(e.target.value)}
              required
              disabled={disabled || busy}
            />
            <TextInput
              id="edit-plot-area"
              label="Diện tích (ha)"
              placeholder="1.5"
              value={areaHectares}
              onChange={(e) => setAreaHectares(e.target.value)}
              required
              disabled={disabled || busy}
            />
          </div>
        ) : (
          <div className="space-y-1.5">
            <label
              htmlFor="edit-plot-kml"
              className="block text-caption text-text-primary"
            >
              Tệp KML (1 lô duy nhất trùng tên “{plot.householdLabel}”)
            </label>
            <input
              id="edit-plot-kml"
              type="file"
              accept=".kml,application/vnd.google-earth.kml+xml,application/xml"
              disabled={disabled || busy}
              onChange={(e) => setKmlFile(e.target.files?.[0] ?? null)}
              className="block w-full text-meta text-text-secondary"
            />
          </div>
        )}

        {error ? (
          <Banner variant="danger" role="alert">
            {error}
          </Banner>
        ) : null}

        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-border-soft pt-4">
          <div className="flex flex-wrap gap-2">
            <Button type="submit" disabled={disabled || busy}>
              <span>{busy ? "Đang lưu…" : "Lưu thay đổi"}</span>
            </Button>
            <Button type="button" variant="outline" onClick={onClose} disabled={busy}>
              <span>Đóng</span>
            </Button>
          </div>

          {!confirmDelete ? (
            <Button
              type="button"
              variant="destructive"
              disabled={disabled || busy}
              onClick={() => setConfirmDelete(true)}
            >
              <span>Xoá lô đất</span>
            </Button>
          ) : (
            <div className="flex items-center gap-2">
              <Button
                type="button"
                variant="destructive"
                disabled={busy}
                onClick={() => void handleDelete()}
              >
                <span>{removePlot.isPending ? "Đang xoá…" : "Xác nhận xoá"}</span>
              </Button>
              <Button
                type="button"
                variant="outline"
                disabled={busy}
                onClick={() => setConfirmDelete(false)}
              >
                <span>Huỷ</span>
              </Button>
            </div>
          )}
        </div>
      </form>
    </section>
  )
}
