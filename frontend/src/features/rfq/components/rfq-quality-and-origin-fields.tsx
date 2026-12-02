import { Checkbox } from "@/shared/ui/checkbox"
import { TextInput } from "@/shared/ui/text-input"
import { VIETNAM_COFFEE_PROVINCES } from "../lib/presentation"

interface RfqQualityAndOriginFieldsProps {
  maxMoisture: string
  maxForeignMatter: string
  maxBlackBroken: string
  selectedProvinces: string[]
  requireEudrPass: boolean
  onMaxMoistureChange: (value: string) => void
  onMaxForeignMatterChange: (value: string) => void
  onMaxBlackBrokenChange: (value: string) => void
  onToggleProvince: (code: string) => void
  onRequireEudrPassChange: (checked: boolean) => void
}

export function RfqQualityAndOriginFields({
  maxMoisture,
  maxForeignMatter,
  maxBlackBroken,
  selectedProvinces,
  requireEudrPass,
  onMaxMoistureChange,
  onMaxForeignMatterChange,
  onMaxBlackBrokenChange,
  onToggleProvince,
  onRequireEudrPassChange,
}: RfqQualityAndOriginFieldsProps) {
  return (
    <>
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
            onChange={(event) => onMaxMoistureChange(event.target.value)}
          />
          <TextInput
            id="rfq-foreign"
            label="Tạp chất tối đa"
            unit="%"
            inputMode="decimal"
            required
            value={maxForeignMatter}
            onChange={(event) => onMaxForeignMatterChange(event.target.value)}
          />
          <TextInput
            id="rfq-black-broken"
            label="Đen vỡ tối đa"
            unit="%"
            inputMode="decimal"
            required
            value={maxBlackBroken}
            onChange={(event) => onMaxBlackBrokenChange(event.target.value)}
          />
        </div>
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
                onClick={() => onToggleProvince(province.code)}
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
        onCheckedChange={(checked) => onRequireEudrPassChange(Boolean(checked))}
        label="Bắt buộc nguồn hàng đạt sàng lọc rừng EUDR"
      />
    </>
  )
}
