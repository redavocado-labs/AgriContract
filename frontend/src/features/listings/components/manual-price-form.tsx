import { useState, type FormEvent } from "react"
import { useQueryClient } from "@tanstack/react-query"

import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { TextInput } from "@/shared/ui/text-input"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import { recordManualPrice } from "../api/manual-price"

function todayYmd(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, "0")
  const d = String(now.getDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

export function ManualPriceForm() {
  const toast = useToast()
  const cache = useQueryClient()
  const [itemName, setItemName] = useState("Cà phê nhân xô Robusta")
  const [province, setProvince] = useState("Đắk Lắk")
  const [priceInput, setPriceInput] = useState("")
  const [capturedAt, setCapturedAt] = useState(todayYmd)
  const [referenceSource, setReferenceSource] = useState("")
  const [reason, setReason] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState(false)
  const submitKey = useIdempotentKey(
    JSON.stringify([
      itemName.trim(),
      province.trim(),
      priceInput.trim(),
      capturedAt,
      referenceSource.trim(),
      reason.trim(),
    ])
  )

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    setError("")
    setSaved(false)

    const cleanedPrice = priceInput.replace(/[.,\s]/g, "")
    const numericPrice = Number(cleanedPrice)
    if (!Number.isFinite(numericPrice) || numericPrice <= 0 || numericPrice > 99_999_999) {
      setError("Nhập đơn giá hợp lệ (₫/kg, lớn hơn 0).")
      return
    }
    if (!itemName.trim() || !province.trim() || !referenceSource.trim() || !reason.trim()) {
      setError("Vui lòng điền đầy đủ các trường bắt buộc.")
      return
    }

    setBusy(true)
    try {
      await recordManualPrice(
        {
          commodity: "COFFEE",
          itemName: itemName.trim(),
          province: province.trim(),
          price: `${Math.round(numericPrice)}.00`,
          capturedAt,
          referenceSource: referenceSource.trim(),
          reason: reason.trim(),
        },
        submitKey.getKey()
      )
      submitKey.reset()
      setSaved(true)
      setPriceInput("")
      setReason("")
      void cache.invalidateQueries({ queryKey: ["reference-prices"] })
      toast.add({ title: "Đã ghi nhận giá tham khảo thủ công.", type: "success" })
    } catch (failure) {
      const parsed = parseApiError(failure)
      setError(parsed.message || "Chưa lưu được giá tham khảo. Kiểm tra lại dữ liệu.")
    } finally {
      setBusy(false)
    }
  }

  return (
    <form
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
      onSubmit={(e) => void handleSubmit(e)}
    >
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <TextInput
          id="manual-price-item"
          label="Mặt hàng"
          value={itemName}
          onChange={(e) => setItemName(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="manual-price-province"
          label="Tỉnh / khu vực"
          value={province}
          onChange={(e) => setProvince(e.target.value)}
          required
          disabled={busy}
        />
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <TextInput
          id="manual-price-vnd"
          label="Đơn giá (₫/kg)"
          inputMode="numeric"
          placeholder="120500"
          value={priceInput}
          onChange={(e) => setPriceInput(e.target.value)}
          required
          disabled={busy}
        />
        <TextInput
          id="manual-price-date"
          label="Ngày áp dụng"
          type="date"
          max={todayYmd()}
          value={capturedAt}
          onChange={(e) => setCapturedAt(e.target.value)}
          required
          disabled={busy}
        />
      </div>

      <TextInput
        id="manual-price-source"
        label="Nguồn tham chiếu"
        placeholder="Ví dụ: Bản tin Hiệp hội Cà phê Ca cao Việt Nam / VNSAT"
        value={referenceSource}
        onChange={(e) => setReferenceSource(e.target.value)}
        required
        disabled={busy}
      />

      <Textarea
        id="manual-price-reason"
        label="Lý do nhập thủ công"
        placeholder="Ví dụ: Nguồn đồng bộ tự động tạm gián đoạn trong ngày."
        rows={3}
        value={reason}
        onChange={(e) => setReason(e.target.value)}
        required
        disabled={busy}
      />

      {error ? (
        <Banner variant="danger" role="alert">
          {error}
        </Banner>
      ) : null}

      {saved ? (
        <Banner variant="success" role="status">
          Đã ghi nhận giá tham khảo và cập nhật lên bảng giá công khai.
        </Banner>
      ) : null}

      <Button type="submit" className="w-full sm:w-auto" disabled={busy}>
        <span>{busy ? "Đang lưu…" : "Ghi nhận giá tham khảo"}</span>
      </Button>
    </form>
  )
}
