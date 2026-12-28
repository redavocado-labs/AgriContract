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
import {
  OfferTermsFinancialSection,
  type Level2Org,
} from "./offer-terms-financial-section"

export function OfferTermsFields({
  register,
  control,
  errors,
  milestones,
  appendMilestone,
  removeMilestone,
  activeOrgs,
  allowlistPending,
  allowlistError,
  allowed,
  busy,
  idPrefix = "offer",
}: {
  register: UseFormRegister<OfferValues>
  control: Control<OfferValues>
  errors: FieldErrors<OfferValues>
  milestones: FieldArrayWithId<OfferValues, "milestones", "id">[]
  appendMilestone: UseFieldArrayAppend<OfferValues, "milestones">
  removeMilestone: UseFieldArrayRemove
  activeOrgs: Level2Org[]
  allowlistPending?: boolean
  allowlistError?: boolean
  allowed: boolean
  busy: boolean
  idPrefix?: string
}) {
  const priceHints = usePriceHints(control)

  return (
    <fieldset disabled={!allowed || busy} className="space-y-5">
      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h3 className="text-h2 font-bold text-text-primary">Giá</h3>
        <div className="grid gap-3 sm:grid-cols-3">
          <TextInput
            id={`${idPrefix}-price`}
            label="Đơn giá thoả thuận"
            unit="₫/kg"
            inputMode="decimal"
            required
            {...register("agreedPrice")}
            error={errors.agreedPrice?.message}
            hint={priceHints.agreed}
          />
          <TextInput
            id={`${idPrefix}-min`}
            label="Giá sàn điều chỉnh"
            unit="₫/kg"
            inputMode="decimal"
            {...register("minimumUnitPrice")}
            error={errors.minimumUnitPrice?.message}
            hint={priceHints.minimum}
          />
          <TextInput
            id={`${idPrefix}-max`}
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
        <h3 className="text-h2 font-bold text-text-primary">Lịch giao hàng</h3>
        {milestones.map((field, index) => (
          <div
            key={field.id}
            className="grid gap-3 rounded-sm border border-border p-3 sm:grid-cols-[auto_1fr_1fr_120px_auto] sm:items-start"
          >
            <span className="flex items-center text-sm font-medium sm:mt-7 sm:h-11">
              Đợt {index + 1}
            </span>
            <TextInput
              id={`${idPrefix}-m-${index}-qty`}
              label="Khối lượng"
              unit="kg"
              inputMode="decimal"
              {...register(`milestones.${index}.committedQuantity`)}
              error={errors.milestones?.[index]?.committedQuantity?.message}
            />
            <DatePicker
              id={`${idPrefix}-m-${index}-date`}
              label="Ngày giao dự kiến"
              {...register(`milestones.${index}.expectedDeliveryDate`)}
              error={errors.milestones?.[index]?.expectedDeliveryDate?.message}
            />
            <TextInput
              id={`${idPrefix}-m-${index}-grace`}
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
        <h3 className="text-h2 font-bold text-text-primary">Chất lượng cam kết</h3>
        <div className="grid gap-3 sm:grid-cols-2">
          <Controller
            name="coffeeType"
            control={control}
            render={({ field }) => (
              <SelectDropdown
                id={`${idPrefix}-type`}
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
            id={`${idPrefix}-moisture`}
            label="Độ ẩm tối đa"
            unit="%"
            inputMode="decimal"
            {...register("moisturePercent")}
            error={errors.moisturePercent?.message}
          />
          <TextInput
            id={`${idPrefix}-foreign`}
            label="Tạp chất tối đa"
            unit="%"
            inputMode="decimal"
            {...register("foreignMatterPercent")}
            error={errors.foreignMatterPercent?.message}
          />
          <TextInput
            id={`${idPrefix}-broken`}
            label="Hạt đen vỡ tối đa"
            unit="%"
            inputMode="decimal"
            {...register("blackBrokenBeansPercent")}
            error={errors.blackBrokenBeansPercent?.message}
          />
        </div>
      </section>

      <OfferTermsFinancialSection
        register={register}
        control={control}
        errors={errors}
        activeOrgs={activeOrgs}
        allowlistPending={allowlistPending}
        allowlistError={allowlistError}
        allowed={allowed}
        busy={busy}
        idPrefix={idPrefix}
      />
    </fieldset>
  )
}
