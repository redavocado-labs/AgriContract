import {
  Controller,
  type Control,
  type FieldErrors,
  type UseFormRegister,
} from "react-hook-form"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import { capabilities } from "../api/capabilities"
import type { OfferValues } from "../schemas/offer"

export function CreateContractFinancialSection({
  register,
  control,
  errors,
}: {
  register: UseFormRegister<OfferValues>
  control: Control<OfferValues>
  errors: FieldErrors<OfferValues>
}) {
  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <h2 className="text-h2 font-bold text-text-primary">Ký quỹ, dung sai và chế tài</h2>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <TextInput
          id="offer-buyer-dep"
          label="Cọc bên mua"
          unit="%"
          inputMode="decimal"
          {...register("buyerDepositRate")}
          error={errors.buyerDepositRate?.message}
          hint="3–10%"
        />
        <TextInput
          id="offer-seller-dep"
          label="Cọc bên bán"
          unit="%"
          inputMode="decimal"
          {...register("sellerDepositRate")}
          error={errors.sellerDepositRate?.message}
        />
        <TextInput
          id="offer-tolerance"
          label="Dung sai hao hụt"
          unit="%"
          inputMode="decimal"
          {...register("toleranceRate")}
          error={errors.toleranceRate?.message}
          hint="0–10%"
        />
        <TextInput
          id="offer-shortfall"
          label="Ngưỡng phạt giao thiếu"
          unit="%"
          inputMode="decimal"
          {...register("shortfallPenaltyThreshold")}
          error={errors.shortfallPenaltyThreshold?.message}
          hint="3–15 %"
        />
        <TextInput
          id="offer-buyer-pen"
          label="Phạt bên mua"
          unit="%"
          inputMode="decimal"
          {...register("buyerPenaltyRate")}
          error={errors.buyerPenaltyRate?.message}
          hint="Tối đa 8 %"
        />
        <TextInput
          id="offer-seller-pen"
          label="Phạt bên bán"
          unit="%"
          inputMode="decimal"
          {...register("sellerPenaltyRate")}
          error={errors.sellerPenaltyRate?.message}
          hint="Tối đa 8 %"
        />
        <TextInput
          id="offer-confirm"
          label="Hạn xác nhận nhận hàng"
          unit="ngày LV"
          inputMode="numeric"
          {...register("buyerConfirmWindowDays")}
          error={errors.buyerConfirmWindowDays?.message}
          hint="2–10 ngày làm việc"
        />
        <TextInput
          id="offer-lead"
          label="Khoá tiền đợt trước hạn giao"
          unit="ngày LV"
          inputMode="numeric"
          {...register("fundingLeadBusinessDays")}
          error={errors.fundingLeadBusinessDays?.message}
          hint="3–60 ngày làm việc"
        />
        {capabilities.offerValidity.enabled ? (
          <TextInput
            id="offer-validity"
            label="Hiệu lực đề nghị"
            unit="ngày LV"
            inputMode="numeric"
            {...register("offerValidityBusinessDays")}
            error={errors.offerValidityBusinessDays?.message}
            hint="Hết thời hạn mà chưa đủ hai chữ ký, đề nghị tự hết hiệu lực. Mỗi lần sửa điều khoản, thời hạn tính lại từ đầu."
          />
        ) : null}
        <Controller
          name="inspectionRequirement"
          control={control}
          render={({ field }) => (
            <SelectDropdown
              id="offer-inspection"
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
      </div>
      <p className="text-xs text-text-secondary">
        Phân bổ giao nhận, chính sách sai lệch chất lượng và luật áp dụng theo
        mẫu hợp đồng cà phê; xem đầy đủ trong chi tiết hợp đồng trước khi ký.
      </p>
    </section>
  )
}
