import {
  Controller,
  type Control,
  type FieldArrayWithId,
  type FieldErrors,
  type UseFieldArrayAppend,
  type UseFieldArrayRemove,
  type UseFormRegister,
} from "react-hook-form"
import { Button } from "@/shared/ui/button"
import { DatePicker } from "@/shared/ui/date-picker"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import type { OfferValues } from "../schemas/offer"
import { usePriceHints } from "./price-hint"

export function CreateContractPricingSchedule({
  register,
  control,
  errors,
  milestones,
  appendMilestone,
  removeMilestone,
}: {
  register: UseFormRegister<OfferValues>
  control: Control<OfferValues>
  errors: FieldErrors<OfferValues>
  milestones: FieldArrayWithId<OfferValues, "milestones", "id">[]
  appendMilestone: UseFieldArrayAppend<OfferValues, "milestones">
  removeMilestone: UseFieldArrayRemove
}) {
  const priceHints = usePriceHints(control)

  return (
    <>
      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h2 font-bold text-text-primary">Giá</h2>
        <div className="grid gap-3 sm:grid-cols-3">
          <TextInput
            id="offer-price"
            label="Đơn giá thoả thuận"
            unit="₫/kg"
            inputMode="decimal"
            required
            {...register("agreedPrice")}
            error={errors.agreedPrice?.message}
            hint={priceHints.agreed}
          />
          <TextInput
            id="offer-min"
            label="Giá sàn điều chỉnh"
            unit="₫/kg"
            inputMode="decimal"
            {...register("minimumUnitPrice")}
            error={errors.minimumUnitPrice?.message}
            hint={priceHints.minimum}
          />
          <TextInput
            id="offer-max"
            label="Giá trần điều chỉnh"
            unit="₫/kg"
            inputMode="decimal"
            {...register("maximumUnitPrice")}
            error={errors.maximumUnitPrice?.message}
            hint={priceHints.maximum}
          />
        </div>
        <p className="text-xs text-text-secondary">
          Giá từng đợt chỉ được điều chỉnh trong biên độ này, khi cả hai bên
          cùng đồng ý và trước khi khoá tiền đợt.
        </p>
      </section>

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h2 font-bold text-text-primary">Lịch giao hàng</h2>
        {milestones.map((field, index) => (
          <div
            key={field.id}
            className="grid gap-3 rounded-sm border border-border p-3 sm:grid-cols-[auto_1fr_1fr_120px_auto] sm:items-start"
          >
            <span className="flex items-center text-sm font-medium sm:mt-7 sm:h-11">
              Đợt {index + 1}
            </span>
            <TextInput
              id={`m-${index}-qty`}
              label="Khối lượng"
              unit="kg"
              inputMode="decimal"
              {...register(`milestones.${index}.committedQuantity`)}
              error={errors.milestones?.[index]?.committedQuantity?.message}
            />
            <DatePicker
              id={`m-${index}-date`}
              label="Ngày giao dự kiến"
              {...register(`milestones.${index}.expectedDeliveryDate`)}
              error={errors.milestones?.[index]?.expectedDeliveryDate?.message}
            />
            <TextInput
              id={`m-${index}-grace`}
              label="Ân hạn"
              unit="ngày"
              inputMode="numeric"
              {...register(`milestones.${index}.graceDays`)}
              error={errors.milestones?.[index]?.graceDays?.message}
            />
            <Button
              type="button"
              variant="ghost"
              className="sm:mt-7"
              disabled={milestones.length === 1}
              onClick={() => removeMilestone(index)}
            >
              Xoá
            </Button>
          </div>
        ))}
        <Button
          type="button"
          variant="outline"
          onClick={() =>
            appendMilestone({
              committedQuantity: "",
              expectedDeliveryDate: "",
              graceDays: 2,
            })
          }
        >
          + Thêm đợt giao
        </Button>
      </section>

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h2 font-bold text-text-primary">Chất lượng cam kết</h2>
        <div className="grid gap-3 sm:grid-cols-2">
          <Controller
            name="coffeeType"
            control={control}
            render={({ field }) => (
              <SelectDropdown
                id="offer-type"
                label="Loại cà phê"
                value={field.value}
                onChange={(v) => v && field.onChange(v)}
                options={[
                  { value: "ROBUSTA", label: "Robusta" },
                  { value: "ARABICA", label: "Arabica" },
                ]}
              />
            )}
          />
          <TextInput
            id="offer-moisture"
            label="Độ ẩm tối đa"
            unit="%"
            inputMode="decimal"
            {...register("moisturePercent")}
            error={errors.moisturePercent?.message}
          />
          <TextInput
            id="offer-foreign"
            label="Tạp chất tối đa"
            unit="%"
            inputMode="decimal"
            {...register("foreignMatterPercent")}
            error={errors.foreignMatterPercent?.message}
          />
          <TextInput
            id="offer-broken"
            label="Hạt đen vỡ tối đa"
            unit="%"
            inputMode="decimal"
            {...register("blackBrokenBeansPercent")}
            error={errors.blackBrokenBeansPercent?.message}
          />
        </div>
      </section>
    </>
  )
}
