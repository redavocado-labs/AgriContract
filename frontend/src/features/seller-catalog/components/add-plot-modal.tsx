import { useEffect, useRef, useState } from "react"

import { ProvinceSelect } from "@/features/listings"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { catalogErrorMessage, type PlotImportResult } from "../api/catalog"
import type { PlotImportPreview } from "../api/inventory"
import {
  useAddPlotManually,
  useImportPlotsKml,
} from "../hooks/use-seller-catalog"
import { usePreviewPlotImport } from "../hooks/use-seller-inventory"
import { kmlReasonLabel } from "../lib/kml-reasons"
import { KmlPreviewSection } from "./kml-preview-section"

const MAX_KML_BYTES = 5 * 1024 * 1024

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
  const previewKml = usePreviewPlotImport()

  const [mode, setMode] = useState<"kml" | "pin">("kml")
  const [householdLabel, setHouseholdLabel] = useState("")
  const [province, setProvince] = useState("DAK_LAK")
  const [latitude, setLatitude] = useState("12.6667")
  const [longitude, setLongitude] = useState("108.0500")
  const [areaHectares, setAreaHectares] = useState("2.5")
  const [kmlFile, setKmlFile] = useState<File | null>(null)
  const [kmlText, setKmlText] = useState("")
  const [kmlPreview, setKmlPreview] = useState<PlotImportPreview | null>(null)
  const [kmlResult, setKmlResult] = useState<PlotImportResult | null>(null)
  const [error, setError] = useState("")
  const feedbackRef = useRef<HTMLDivElement>(null)
  const submission = useRef<{ signature: string; key: string } | null>(null)

  /** Same content keeps its key, so a retry after a lost response cannot save twice (D-03). */
  function idempotencyKeyFor(input: object): string {
    const signature = JSON.stringify(input)
    if (submission.current?.signature !== signature) {
      submission.current = { signature, key: newIdempotencyKey() }
    }
    return submission.current.key
  }

  useEffect(() => {
    if (error || kmlResult) {
      feedbackRef.current?.scrollIntoView?.({ block: "nearest" })
    }
  }, [error, kmlResult])

  const busy =
    addPlot.isPending || importKml.isPending || previewKml.isPending
  const hasValidPreviewPlots = Boolean(
    kmlPreview && kmlPreview.plots.some((item) => item.ok)
  )

  async function handlePreviewKml() {
    setError("")
    setKmlResult(null)
    if (!kmlFile) {
      setError("Vui lòng chọn tệp ranh giới KML (.kml, tối đa 5 MB).")
      return
    }
    if (kmlFile.size > MAX_KML_BYTES) {
      setError("Tệp KML vượt quá 5 MB. Vui lòng chia nhỏ tệp rồi tải lại.")
      return
    }
    try {
      const content = await kmlFile.text()
      const preview = await previewKml.mutateAsync({
        declaredProvince: province,
        kmlContent: content,
      })
      setKmlText(content)
      setKmlPreview(preview)
    } catch (err) {
      setKmlPreview(null)
      setError(catalogErrorMessage(err))
    }
  }

  async function handleSubmit() {
    setError("")
    setKmlResult(null)

    if (mode === "kml") {
      if (!kmlPreview) {
        await handlePreviewKml()
        return
      }
      if (!hasValidPreviewPlots || !kmlText) {
        setError(
          "Không có lô đất hợp lệ nào để nhập. Vui lòng chọn tệp KML khác."
        )
        return
      }
      try {
        const input = { declaredProvince: province, kmlContent: kmlText }
        const result = await importKml.mutateAsync({
          ...input,
          idempotencyKey: idempotencyKeyFor(input),
        })
        submission.current = null
        const importedCount = result.created.length + result.updated.length
        toast.add({
          title: `Đã nhập ${importedCount} lô đất từ tệp KML.`,
          type: "success",
        })
        if (result.rejected.length > 0) {
          setKmlResult(result)
        } else {
          setKmlFile(null)
          setKmlText("")
          setKmlPreview(null)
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
    if (
      !Number.isFinite(lat) ||
      !Number.isFinite(lng) ||
      !Number.isFinite(area) ||
      area <= 0
    ) {
      setError("Toạ độ và diện tích phải là số hợp lệ.")
      return
    }
    try {
      const input = {
        householdLabel: householdLabel.trim(),
        declaredProvince: province,
        latitude: lat,
        longitude: lng,
        areaHectares: area,
      }
      await addPlot.mutateAsync({
        input,
        idempotencyKey: idempotencyKeyFor(input),
      })
      submission.current = null
      toast.add({ title: "Đã thêm lô đất mới", type: "success" })
      setHouseholdLabel("")
      onClose()
    } catch (err) {
      setError(catalogErrorMessage(err))
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={(next) => !next && !busy && onClose()}
      title="Thêm lô đất mới"
      size={mode === "kml" && kmlPreview ? "lg" : "md"}
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            onClick={onClose}
            disabled={busy}
          >
            <span>{kmlResult ? "Đóng" : "Huỷ"}</span>
          </Button>
          {kmlResult ? null : mode === "kml" && !kmlPreview ? (
            <Button
              type="button"
              disabled={busy || !kmlFile}
              onClick={() => void handlePreviewKml()}
            >
              <span>
                {previewKml.isPending
                  ? "Đang kiểm tra tệp…"
                  : "Xem trước ranh giới"}
              </span>
            </Button>
          ) : (
            <Button
              type="button"
              disabled={busy || (mode === "kml" && !hasValidPreviewPlots)}
              onClick={() => void handleSubmit()}
            >
              <span>
                {busy
                  ? "Đang lưu…"
                  : mode === "kml"
                    ? "Xác nhận nhập lô đất"
                    : "Lưu lô đất"}
              </span>
            </Button>
          )}
        </>
      }
    >
      <div className="space-y-4">
        <SegmentedControl
          aria-label="Phương thức thêm lô đất"
          value={mode}
          onChange={(v) => {
            setMode(v as "kml" | "pin")
            setError("")
            setKmlPreview(null)
            setKmlResult(null)
          }}
          options={[
            { key: "kml", label: "Tải tệp KML" },
            { key: "pin", label: "Ghim GPS thủ công" },
          ]}
        />

        <ProvinceSelect
          id="add-plot-province"
          label="Tỉnh khai báo"
          value={province}
          onChange={(next) => {
            setProvince(next)
            setKmlPreview(null)
            setKmlResult(null)
          }}
          disabled={busy}
        />

        {mode === "kml" ? (
          <div className="space-y-3">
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
                  setKmlText("")
                  setKmlPreview(null)
                  setKmlResult(null)
                  setError("")
                }}
                className="block w-full rounded-sm border border-border bg-surface px-3 py-2 text-meta text-text-secondary"
              />
              <p className="text-caption text-text-secondary">
                Kiểm tra trước ranh giới và lỗi trên bản đồ. Chưa có lô đất nào
                được lưu cho tới khi bạn bấm xác nhận nhập.
              </p>
            </div>

            {kmlPreview && !kmlResult ? <KmlPreviewSection preview={kmlPreview} /> : null}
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

        <div ref={feedbackRef} className="space-y-4 empty:hidden">
          {kmlResult && kmlResult.rejected.length > 0 ? (
            <Banner variant="warning" role="status">
              <div className="space-y-1">
                <p className="font-semibold">
                  {`Đã lưu ${kmlResult.created.length + kmlResult.updated.length} lô; có ${kmlResult.rejected.length} lô bị từ chối:`}
                </p>
                <ul className="list-disc pl-4 text-caption">
                  {kmlResult.rejected.map((r, idx) => (
                    <li key={`${r.placemark}-${idx}`}>
                      {`${r.placemark}: ${kmlReasonLabel(r.reason)}`}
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
        </div>
      </div>
    </Modal>
  )
}
