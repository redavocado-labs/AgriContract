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

interface Level2Org {
  name: string
  active?: boolean
}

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
  const currentOrgs = activeOrgs.map((org) => org.name)
  return (
    <fieldset disabled={!allowed || busy} className="space-y-5">
      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h3 className="text-lg">Giá</h3>
        <div className="grid gap-3 sm:grid-cols-3">
          <TextInput
            id={`${idPrefix}-price`}
            label="Đơn giá thoả thuận"
            unit="₫/kg"
            inputMode="decimal"
            required
            {...register("agreedPrice")}
            error={errors.agreedPrice?.message}
          />
          <TextInput
            id={`${idPrefix}-min`}
            label="Giá sàn điều chỉnh"
            unit="₫/kg"
            inputMode="decimal"
            {...register("minimumUnitPrice")}
            error={errors.minimumUnitPrice?.message}
          />
          <TextInput
            id={`${idPrefix}-max`}
            label="Giá trần điều chỉnh"
            unit="₫/kg"
            inputMode="decimal"
            {...register("maximumUnitPrice")}
            error={errors.maximumUnitPrice?.message}
          />
        </div>
        <p className="text-xs text-text-secondary">
          Giá từng đợt chỉ được điều chỉnh trong biên độ này, khi cả hai bên
          cùng đồng ý và trước khi khoá tiền đợt.
        </p>
      </section>

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h3 className="text-lg">Lịch giao hàng</h3>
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
        <h3 className="text-lg">Chất lượng cam kết</h3>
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

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h3 className="text-lg">Ký quỹ, dung sai và chế tài</h3>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <TextInput
            id={`${idPrefix}-buyer-dep`}
            label="Cọc bên mua"
            unit="%"
            inputMode="decimal"
            {...register("buyerDepositRate")}
            error={errors.buyerDepositRate?.message}
            hint="3–10%"
          />
          <TextInput
            id={`${idPrefix}-seller-dep`}
            label="Cọc bên bán"
            unit="%"
            inputMode="decimal"
            {...register("sellerDepositRate")}
            error={errors.sellerDepositRate?.message}
          />
          <TextInput
            id={`${idPrefix}-tolerance`}
            label="Dung sai hao hụt"
            unit="%"
            inputMode="decimal"
            {...register("toleranceRate")}
            error={errors.toleranceRate?.message}
            hint="0–10%"
          />
          <TextInput
            id={`${idPrefix}-shortfall`}
            label="Ngưỡng phạt giao thiếu"
            unit="%"
            inputMode="decimal"
            {...register("shortfallPenaltyThreshold")}
            error={errors.shortfallPenaltyThreshold?.message}
            hint="3–15 %"
          />
          <TextInput
            id={`${idPrefix}-buyer-pen`}
            label="Phạt bên mua"
            unit="%"
            inputMode="decimal"
            {...register("buyerPenaltyRate")}
            error={errors.buyerPenaltyRate?.message}
            hint="Tối đa 8 %"
          />
          <TextInput
            id={`${idPrefix}-seller-pen`}
            label="Phạt bên bán"
            unit="%"
            inputMode="decimal"
            {...register("sellerPenaltyRate")}
            error={errors.sellerPenaltyRate?.message}
            hint="Tối đa 8 %"
          />
          <TextInput
            id={`${idPrefix}-confirm`}
            label="Hạn xác nhận nhận hàng"
            unit="ngày LV"
            inputMode="numeric"
            {...register("buyerConfirmWindowDays")}
            error={errors.buyerConfirmWindowDays?.message}
            hint="2–10 ngày làm việc"
          />
          <TextInput
            id={`${idPrefix}-lead`}
            label="Khoá tiền đợt trước hạn giao"
            unit="ngày LV"
            inputMode="numeric"
            {...register("fundingLeadBusinessDays")}
            error={errors.fundingLeadBusinessDays?.message}
            hint="3–60 ngày làm việc"
          />
          <Controller
            name="inspectionRequirement"
            control={control}
            render={({ field }) => (
              <SelectDropdown
                id={`${idPrefix}-inspection`}
                label="Giám định"
                value={field.value}
                onChange={(v) => v && field.onChange(v)}
                options={[
                  {
                    value: "NONE_UNLESS_DISPUTED",
                    label: "Chỉ khi có tranh chấp",
                  },
                  {
                    value: "MANDATORY_BEFORE_SETTLEMENT",
                    label: "Bắt buộc trước tất toán",
                  },
                ]}
              />
            )}
          />
          <Controller
            name="level2InspectorOrg"
            control={control}
            render={({ field }) => {
              const current = field.value ?? ""
              const names =
                current && !currentOrgs.includes(current)
                  ? [current, ...currentOrgs]
                  : currentOrgs
              return (
                <SelectDropdown
                  id={`${idPrefix}-level2-org`}
                  label="Tổ chức giám định cấp 2 (tuỳ chọn)"
                  disabled={!allowed || busy || allowlistPending}
                  value={current}
                  onChange={(v) => field.onChange(v ?? "")}
                  options={[
                    { value: "", label: "Không chọn" },
                    ...names.map((name) => ({ value: name, label: name })),
                  ]}
                  error={errors.level2InspectorOrg?.message}
                />
              )
            }}
          />
        </div>
        {allowlistError && (
          <p className="text-xs text-warning">
            Chưa tải được danh sách tổ chức giám định cấp 2 đang hoạt động. Bạn
            vẫn có thể gửi đề nghị với lựa chọn Không chọn.
          </p>
        )}
        <p className="text-xs text-text-secondary">
          Phân bổ giao nhận, chính sách sai lệch chất lượng và luật áp dụng theo
          mẫu VN_COFFEE_B2B; xem đầy đủ trong chi tiết hợp đồng trước khi ký.
        </p>
      </section>
    </fieldset>
  )
}
