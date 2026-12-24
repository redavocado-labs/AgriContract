import { Banner } from "@/shared/ui/banner"
import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { DatePicker } from "@/shared/ui/date-picker"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import type { ParticipantRole } from "../types/contract"
import { filterStatusOptions } from "../types/presentation"

interface ContractsFilterSheetProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  availableRoles: readonly string[]
  role: ParticipantRole
  status: string
  needsMySignature: boolean
  from: string
  to: string
  dateRangeInvalid: boolean
  hasActiveFilters: boolean
  onRoleChange: (role: ParticipantRole) => void
  onStatusChange: (status: string | null) => void
  onNeedsMySignatureChange: (checked: boolean) => void
  onFromChange: (value: string | null) => void
  onToChange: (value: string | null) => void
  onClearAll: () => void
}

export function ContractsFilterSheet({
  open,
  onOpenChange,
  availableRoles,
  role,
  status,
  needsMySignature,
  from,
  to,
  dateRangeInvalid,
  hasActiveFilters,
  onRoleChange,
  onStatusChange,
  onNeedsMySignatureChange,
  onFromChange,
  onToChange,
  onClearAll,
}: ContractsFilterSheetProps) {
  return (
    <BottomSheet
      open={open}
      onOpenChange={onOpenChange}
      title="Lọc hợp đồng"
      description="Lọc danh sách theo vai trò, trạng thái, lượt ký và khoảng ngày tạo."
    >
      <div className="space-y-4">
        <SelectDropdown
          id="contract-role"
          label="Vai trò của bạn"
          value={role}
          options={availableRoles
            .filter((r) => r === "BUYER" || r === "SELLER")
            .map((r) => ({
              value: r,
              label: r === "BUYER" ? "Bên mua" : "Bên bán",
            }))}
          onChange={(v) => {
            if (v === "BUYER" || v === "SELLER") {
              onRoleChange(v)
            }
          }}
        />
        <SelectDropdown
          id="contract-status"
          label="Trạng thái"
          value={status || "ALL"}
          options={[
            { value: "ALL", label: "Tất cả trạng thái" },
            ...filterStatusOptions,
          ]}
          onChange={(v) => onStatusChange(v === "ALL" ? null : (v ?? null))}
        />
        <Checkbox
          checked={needsMySignature}
          onCheckedChange={(checked) =>
            onNeedsMySignatureChange(Boolean(checked))
          }
          label="Chỉ xem hợp đồng đang chờ tôi ký"
        />
        <div className="grid gap-3 sm:grid-cols-2">
          <DatePicker
            id="contract-filter-from"
            label="Từ ngày"
            value={from}
            onChange={(event) => onFromChange(event.target.value || null)}
          />
          <DatePicker
            id="contract-filter-to"
            label="Đến ngày"
            value={to}
            onChange={(event) => onToChange(event.target.value || null)}
          />
        </div>
        {dateRangeInvalid ? (
          <Banner role="alert" variant="danger">
            Ngày bắt đầu phải nhỏ hơn hoặc bằng ngày kết thúc.
          </Banner>
        ) : null}
        <div className="flex flex-col-reverse gap-2 pt-2 sm:flex-row sm:justify-end">
          {hasActiveFilters ? (
            <Button
              variant="outline"
              onClick={onClearAll}
              className="w-full sm:w-auto"
            >
              <span>Xoá lọc</span>
            </Button>
          ) : null}
          <Button
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Áp dụng</span>
          </Button>
        </div>
      </div>
    </BottomSheet>
  )
}
