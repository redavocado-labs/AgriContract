import { useState } from "react"

import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { DatePicker } from "@/shared/ui/date-picker"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { Textarea } from "@/shared/ui/textarea"
import type { CoffeeType, RfqInput, RfqResponse } from "../api/rfq"
import { VIETNAM_COFFEE_PROVINCES } from "../lib/presentation"

interface RfqFormProps {
  initial?: RfqResponse
  lockCoffeeType?: boolean
  submitLabel: string
  secondaryLabel?: string
  busy?: boolean
  errorMessage?: string | null
  onSubmit: (input: RfqInput, publishImmediately: boolean) => void
  onCancel?: () => void
}

function defaultNeedByDate(): string {
  return new Date(Date.now() + 21 * 86_400_000).toISOString().slice(0, 10)
}

function formatPriceInput(raw: string): string {
  const numeric = Number(raw.replace(/[^\d.]/g, ""))
  if (!Number.isFinite(numeric) || numeric <= 0) return ""
  return numeric.toFixed(2)
}

export function RfqForm({
  initial,
  lockCoffeeType = false,
  submitLabel,
  secondaryLabel,
  busy = false,
  errorMessage,
  onSubmit,
  onCancel,
}: RfqFormProps) {
  const [coffeeType, setCoffeeType] = useState<CoffeeType>(
    initial?.coffeeType ?? "ROBUSTA"
  )
  const [quantityKg, setQuantityKg] = useState(
    initial ? String(initial.quantityKg) : "10000"
  )
  const [priceCeiling, setPriceCeiling] = useState(
    initial ? String(Math.round(Number(initial.priceCeiling))) : "120000"
  )
  const [maxMoisture, setMaxMoisture] = useState(
    initial ? String(initial.maxMoisturePercent) : "12.5"
  )
  const [maxForeignMatter, setMaxForeignMatter] = useState(
    initial ? String(initial.maxForeignMatterPercent) : "0.5"
  )
  const [maxBlackBroken, setMaxBlackBroken] = useState(
    initial ? String(initial.maxBlackBrokenBeansPercent) : "2"
  )
  const [needByDate, setNeedByDate] = useState(
    initial?.needByDate ?? defaultNeedByDate()
  )
  const [selectedProvinces, setSelectedProvinces] = useState<string[]>(
    initial?.sourceProvinceCodes ?? []
  )
  const [requireEudrPass, setRequireEudrPass] = useState(
    initial?.requireEudrPass ?? false
  )
  const [validityDays, setValidityDays] = useState("14")
  const [note, setNote] = useState(initial?.note ?? "")
  const [fieldError, setFieldError] = useState<string | null>(null)

  function toggleProvince(code: string) {
    setSelectedProvinces((prev) =>
      prev.includes(code) ? prev.filter((item) => item !== code) : [...prev, code]
    )
  }

  function buildPayload(): RfqInput | null {
    const qty = Number(quantityKg)
    const moisture = Number(maxMoisture)
    const foreign = Number(maxForeignMatter)
    const blackBroken = Number(maxBlackBroken)
    const formattedPrice = formatPriceInput(priceCeiling)
    const days = Number(validityDays)

    if (!Number.isFinite(qty) || qty <= 0) {
      setFieldError("Khối lượng cần mua phải lớn hơn 0 kg.")
      return null
    }
    if (!formattedPrice) {
      setFieldError("Giá trần phải lớn hơn 0 ₫/kg.")
      return null
    }
    if (
      !Number.isFinite(moisture) ||
      moisture <= 0 ||
      moisture > 100 ||
      !Number.isFinite(foreign) ||
      foreign <= 0 ||
      foreign > 100 ||
      !Number.isFinite(blackBroken) ||
      blackBroken <= 0 ||
      blackBroken > 100
    ) {
      setFieldError("Ba chỉ số chất lượng tối đa phải nằm trong khoảng 0,01–100 %.")
      return null
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(needByDate)) {
      setFieldError("Chọn ngày cần nhận hàng hợp lệ.")
      return null
    }
    if (!Number.isInteger(days) || days < 1 || days > 30) {
      setFieldError("Hạn mở yêu cầu báo giá từ 1 đến 30 ngày.")
      return null
    }

    setFieldError(null)
    const expiresAt = initial?.expiresAt
      ? initial.expiresAt
      : new Date(Date.now() + days * 86_400_000).toISOString()

    return {
      coffeeType,
      quantityKg: qty,
      priceCeiling: formattedPrice,
      maxMoisturePercent: moisture,
      maxForeignMatterPercent: foreign,
      maxBlackBrokenBeansPercent: blackBroken,
      sourceProvinceCodes: selectedProvinces,
      needByDate,
      requireEudrPass,
      expiresAt,
      note: note.trim() ? note.trim() : null,
    }
  }

  function handleAction(publishImmediately: boolean) {
    const payload = buildPayload()
    if (!payload) return
    onSubmit(payload, publishImmediately)
  }

  const activeError = fieldError ?? errorMessage

  return (
    <form
      className="space-y-6 rounded-lg border border-border bg-surface p-5 sm:p-6"
      onSubmit={(event) => {
        event.preventDefault()
        handleAction(false)
      }}
    >
      <div className="space-y-2">
        <div className="text-body-sm font-medium text-text-primary">
          Loại cà phê
        </div>
        {lockCoffeeType ? (
          <p className="text-caption text-text-secondary">
            {coffeeType === "ARABICA" ? "Arabica" : "Robusta"} — không thể đổi loại cà phê khi yêu cầu đang mở tìm nguồn.
          </p>
        ) : (
          <SegmentedControl
            options={[
              { key: "ROBUSTA", label: "Robusta" },
              { key: "ARABICA", label: "Arabica" },
            ]}
            value={coffeeType}
            onChange={(value) => setCoffeeType(value as CoffeeType)}
            aria-label="Chọn loại cà phê"
          />
        )}
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <TextInput
          id="rfq-qty"
          label="Khối lượng cần"
          unit="kg"
          inputMode="decimal"
          required
          value={quantityKg}
          onChange={(event) => setQuantityKg(event.target.value)}
        />
        <TextInput
          id="rfq-price"
          label="Giá trần mục tiêu"
          unit="₫/kg"
          inputMode="numeric"
          required
          value={priceCeiling}
          onChange={(event) => setPriceCeiling(event.target.value)}
        />
      </div>

      <div className="space-y-2">
        <div className="text-body-sm font-medium text-text-primary">
          Ngưỡng chất lượng tối đa (chiếm 40/100 điểm phù hợp)
        </div>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
          <TextInput
            id="rfq-moisture"
            label="Độ ẩm tối đa"
            unit="%"
            inputMode="decimal"
            required
            value={maxMoisture}
            onChange={(event) => setMaxMoisture(event.target.value)}
          />
          <TextInput
            id="rfq-foreign"
            label="Tạp chất tối đa"
            unit="%"
            inputMode="decimal"
            required
            value={maxForeignMatter}
            onChange={(event) => setMaxForeignMatter(event.target.value)}
          />
          <TextInput
            id="rfq-black-broken"
            label="Đen vỡ tối đa"
            unit="%"
            inputMode="decimal"
            required
            value={maxBlackBroken}
            onChange={(event) => setMaxBlackBroken(event.target.value)}
          />
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <DatePicker
          id="rfq-need-by"
          label="Cần hàng trước ngày"
          required
          value={needByDate}
          onChange={(event) => setNeedByDate(event.target.value)}
        />
        {!initial ? (
          <TextInput
            id="rfq-validity-days"
            label="Hạn mở yêu cầu"
            unit="ngày"
            inputMode="numeric"
            value={validityDays}
            onChange={(event) => setValidityDays(event.target.value)}
          />
        ) : null}
      </div>

      <div className="space-y-2">
        <div className="text-body-sm font-medium text-text-primary">
          Tỉnh nguồn hàng ưu tiên (bỏ trống nếu nhận mọi tỉnh)
        </div>
        <div className="flex flex-wrap gap-2">
          {VIETNAM_COFFEE_PROVINCES.map((province) => {
            const checked = selectedProvinces.includes(province.code)
            return (
              <button
                key={province.code}
                type="button"
                aria-pressed={checked}
                onClick={() => toggleProvince(province.code)}
                className={
                  checked
                    ? "min-h-11 cursor-pointer rounded-full border border-primary bg-primary-tint px-4 text-caption font-semibold text-primary"
                    : "min-h-11 cursor-pointer rounded-full border border-border-strong bg-surface px-4 text-caption font-medium text-text-secondary hover:bg-surface-muted"
                }
              >
                <span>{province.label}</span>
              </button>
            )
          })}
        </div>
      </div>

      <Checkbox
        id="rfq-eudr"
        checked={requireEudrPass}
        onCheckedChange={(checked) => setRequireEudrPass(Boolean(checked))}
        label="Bắt buộc nguồn hàng đạt sàng lọc rừng EUDR"
      />

      <Textarea
        id="rfq-note"
        label="Ghi chú thêm cho bên bán (tuỳ chọn)"
        rows={3}
        placeholder="VD: Ưu tiên sàn 16–18, chia 2 đợt giao..."
        value={note}
        onChange={(event) => setNote(event.target.value)}
      />

      {activeError ? (
        <p role="alert" className="text-caption font-medium text-danger">
          {activeError}
        </p>
      ) : null}

      <div className="flex flex-col gap-3 sm:flex-row">
        <Button
          type="submit"
          size="lg"
          disabled={busy}
          className="w-full sm:w-auto"
        >
          <span>{busy ? "Đang lưu…" : submitLabel}</span>
        </Button>
        {secondaryLabel ? (
          <Button
            type="button"
            variant="outline"
            size="lg"
            disabled={busy}
            className="w-full sm:w-auto"
            onClick={() => handleAction(true)}
          >
            <span>{secondaryLabel}</span>
          </Button>
        ) : null}
        {onCancel ? (
          <Button
            type="button"
            variant="ghost"
            size="lg"
            disabled={busy}
            className="w-full sm:w-auto"
            onClick={onCancel}
          >
            <span>Huỷ</span>
          </Button>
        ) : null}
      </div>
    </form>
  )
}
