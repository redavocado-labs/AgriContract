import { useState } from "react"

import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { useAddPlotManually } from "../hooks/use-seller-catalog"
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
  const [householdLabel, setHouseholdLabel] = useState("")
  const [province, setProvince] = useState<ProvinceCode>("DAK_LAK")
  const [latitude, setLatitude] = useState("12.6667")
  const [longitude, setLongitude] = useState("108.0500")
  const [areaHectares, setAreaHectares] = useState("2.5")
  const [error, setError] = useState("")

  async function handleSubmit() {
    setError("")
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
      setError(parseApiError(err).message)
    }
  }

  return (
    <Modal open={open} onOpenChange={(next) => !next && onClose()} title="Thêm lô đất mới">
      <div className="space-y-4">
        <TextInput
          label="Tên hộ / tên lô đất"
          placeholder="VD: Hộ Y Blưk Niê — Cư M’gar"
          value={householdLabel}
          onChange={(e) => setHouseholdLabel(e.target.value)}
        />
        <SelectDropdown
          id="add-plot-province"
          label="Tỉnh khai báo"
          value={province}
          options={PROVINCES.map((p) => ({ value: p.value, label: p.label }))}
          onChange={(v) => {
            if (v) setProvince(v as ProvinceCode)
          }}
        />
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <TextInput
            label="Vĩ độ (latitude)"
            value={latitude}
            onChange={(e) => setLatitude(e.target.value)}
          />
          <TextInput
            label="Kinh độ (longitude)"
            value={longitude}
            onChange={(e) => setLongitude(e.target.value)}
          />
        </div>
        <TextInput
          label="Diện tích khai báo (ha)"
          value={areaHectares}
          onChange={(e) => setAreaHectares(e.target.value)}
        />
        {error ? <p className="text-caption font-semibold text-danger">{error}</p> : null}
        <div className="flex flex-col gap-2 sm:flex-row sm:justify-end">
          <Button type="button" variant="outline" onClick={onClose}>
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            disabled={addPlot.isPending}
            onClick={() => void handleSubmit()}
          >
            <span>{addPlot.isPending ? "Đang lưu…" : "Lưu lô đất"}</span>
          </Button>
        </div>
      </div>
    </Modal>
  )
}
