import { useState } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage, type PlotImportResult } from "../api/catalog"
import {
  useAddPlotManually,
  useImportPlotsKml,
} from "../hooks/use-seller-catalog"
import { PROVINCES, type ProvinceCode } from "../lib/provinces"

export function AddPlotModal({
  open,
  onClose,
}: {
  open: boolean
  onClose: () => void
}) {
  const toast = useToast()
  const addPlot = useAddPlotManually()
  const importKml = useImportPlotsKml()

  const [mode, setMode] = useState<"kml" | "pin">("kml")
  const [householdLabel, setHouseholdLabel] = useState("")
  const [province, setProvince] = useState<ProvinceCode>("DAK_LAK")
  const [latitude, setLatitude] = useState("12.6667")
  const [longitude, setLongitude] = useState("108.0500")
  const [areaHectares, setAreaHectares] = useState("2.5")
  const [kmlFile, setKmlFile] = useState<File | null>(null)
  const [kmlResult, setKmlResult] = useState<PlotImportResult | null>(null)
  const [error, setError] = useState("")

  const busy = addPlot.isPending || importKml.isPending

  async function handleSubmit() {
    setError("")
    setKmlResult(null)

    if (mode === "kml") {
      if (!kmlFile) {
        setError("Vui lòng chọn tệp ranh giới KML (.kml, tối đa 5 MB).")
        return
      }
      try {
        const kmlContent = await kmlFile.text()
        const result = await importKml.mutateAsync({
          declaredProvince: province,
          kmlContent,
          idempotencyKey: newIdempotencyKey(),
        })
        const importedCount = result.created.length + result.updated.length
        toast.add({
          title: `Đã nhập ${importedCount} lô đất từ tệp KML.`,
          type: "success",
        })
        if (result.rejected.length > 0) {
          setKmlResult(result)
        } else {
          setKmlFile(null)
          onClose()
        }
      } catch (err) {
        setError(catalogErrorMessage(err))
      }
      return
    }

    const lat = Number(latitude)
    const lng = Number(longitude)
    const area = Number(areaHectares)
    if (!householdLabel.trim()) {
      setError("Vui lòng nhập tên hộ / tên lô đất.")
      return
    }
    if (!Number.isFinite(lat) || !Number.isFinite(lng) || !Number.isFinite(area) || area <= 0) {
      setError("Toạ độ và diện tích phải là số hợp lệ.")
      return
    }
    try {
      await addPlot.mutateAsync({
        input: {
          householdLabel: householdLabel.trim(),
          declaredProvince: province,
          latitude: lat,
          longitude: lng,
          areaHectares: area,
        },
        idempotencyKey: newIdempotencyKey(),
      })
      toast.add({ title: "Đã thêm lô đất mới", type: "success" })
      setHouseholdLabel("")
      onClose()
    } catch (err) {
      setError(catalogErrorMessage(err))
    }
  }

  return (
    <Modal open={open} onOpenChange={(next) => !next && onClose()} title="Thêm lô đất mới">
      <div className="space-y-4">
        <SegmentedControl
          aria-label="Phương thức thêm lô đất"
          value={mode}
          onChange={(v) => {
            setMode(v as "kml" | "pin")
            setError("")
            setKmlResult(null)
          }}
          options={[
            { key: "kml", label: "Tải tệp KML" },
            { key: "pin", label: "Ghim GPS thủ công" },
          ]}
        />

        <SelectDropdown
          id="add-plot-province"
          label="Tỉnh khai báo"
          value={province}
          options={PROVINCES.map((p) => ({ value: p.value, label: p.label }))}
          onChange={(v) => {
            if (v) setProvince(v as ProvinceCode)
          }}
          disabled={busy}
        />

        {mode === "kml" ? (
          <div className="space-y-2">
            <label
              htmlFor="add-plot-kml-file"
              className="block text-caption text-text-primary"
            >
              Tệp ranh giới KML (tối đa 5 MB)
            </label>
            <input
              id="add-plot-kml-file"
              type="file"
              accept=".kml,application/vnd.google-earth.kml+xml,application/xml"
              disabled={busy}
              onChange={(e) => {
                setKmlFile(e.target.files?.[0] ?? null)
                setError("")
              }}
              className="block w-full rounded-sm border border-border bg-surface px-3 py-2 text-meta text-text-secondary"
            />
            <p className="text-caption text-text-secondary">
              Mỗi placemark trong tệp KML được lưu thành một lô đất theo tên hộ
              khai báo trong tệp.
            </p>
          </div>
        ) : (
          <>
            <TextInput
              label="Tên hộ / tên lô đất"
              placeholder="VD: Hộ Y Blưk Niê — Cư M’gar"
              value={householdLabel}
              onChange={(e) => setHouseholdLabel(e.target.value)}
              disabled={busy}
            />
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <TextInput
                label="Vĩ độ (latitude)"
                value={latitude}
                onChange={(e) => setLatitude(e.target.value)}
                disabled={busy}
              />
              <TextInput
                label="Kinh độ (longitude)"
                value={longitude}
                onChange={(e) => setLongitude(e.target.value)}
                disabled={busy}
              />
            </div>
            <TextInput
              label="Diện tích khai báo (ha)"
              value={areaHectares}
              onChange={(e) => setAreaHectares(e.target.value)}
              disabled={busy}
            />
          </>
        )}

        {kmlResult && kmlResult.rejected.length > 0 ? (
          <Banner variant="warning" role="status">
            <div className="space-y-1">
              <p className="font-semibold">
                {`Đã lưu ${kmlResult.created.length + kmlResult.updated.length} lô; có ${kmlResult.rejected.length} lô bị từ chối:`}
              </p>
              <ul className="list-disc pl-4 text-caption">
                {kmlResult.rejected.map((r, idx) => (
                  <li key={`${r.placemark}-${idx}`}>
                    {`${r.placemark}: ${r.reason}`}
                  </li>
                ))}
              </ul>
            </div>
          </Banner>
        ) : null}

        {error ? (
          <Banner variant="danger" role="alert">
            {error}
          </Banner>
        ) : null}

        <div className="flex flex-col gap-2 sm:flex-row sm:justify-end">
          <Button type="button" variant="outline" onClick={onClose} disabled={busy}>
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            disabled={busy}
            onClick={() => void handleSubmit()}
          >
            <span>
              {busy
                ? "Đang lưu…"
                : mode === "kml"
                  ? "Nhập tệp KML"
                  : "Lưu lô đất"}
            </span>
          </Button>
        </div>
      </div>
    </Modal>
  )
}
