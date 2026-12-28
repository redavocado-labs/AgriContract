import {
  Controller,
  type Control,
  type FieldErrors,
  type UseFormRegister,
} from "react-hook-form"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import type { OfferValues } from "../schemas/offer"

export interface Level2Org {
  name: string
  active?: boolean
}

export function OfferTermsFinancialSection({
  register,
  control,
  errors,
  activeOrgs,
  allowlistPending,
  allowlistError,
  allowed,
  busy,
  idPrefix,
}: {
  register: UseFormRegister<OfferValues>
  control: Control<OfferValues>
  errors: FieldErrors<OfferValues>
  activeOrgs: Level2Org[]
  allowlistPending?: boolean
  allowlistError?: boolean
  allowed: boolean
  busy: boolean
  idPrefix: string
}) {
  const currentOrgs = activeOrgs.map((org) => org.name)
  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <h3 className="text-h2 font-bold text-text-primary">Ký quỹ, dung sai và chế tài</h3>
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
          Chưa tải được danh sách tổ chức giám định cấp 2 đang hoạt động. Bạn vẫn
          có thể gửi đề nghị với lựa chọn Không chọn.
        </p>
      )}
      <p className="text-xs text-text-secondary">
        Phân bổ giao nhận, chính sách sai lệch chất lượng và luật áp dụng theo
        mẫu hợp đồng cà phê; xem đầy đủ trong chi tiết hợp đồng trước khi ký.
      </p>
    </section>
  )
}
