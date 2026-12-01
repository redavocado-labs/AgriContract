import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import type { SettlementResultDraft } from "../lib/settlement-result"

/**
 * Reusable normalized InspectionSettlementResultV1 form fields shared between
 * L1.5 Inspector submission and L2 Operator intake confirmation/manual upload.
 */
export function InspectionSettlementResultFields({
  idPrefix = "insp",
  draft,
  onChange,
  disabled = false,
}: {
  idPrefix?: string
  draft: SettlementResultDraft
  onChange: (next: SettlementResultDraft) => void
  disabled?: boolean
}) {
  return (
    <div className="space-y-4">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <TextInput
          id={`${idPrefix}-measured`}
          label="Khối lượng thực cân"
          unit="kg"
          required
          disabled={disabled}
          placeholder="9850"
          value={draft.measuredQty}
          onChange={(event) =>
            onChange({ ...draft, measuredQty: event.target.value })
          }
        />
        <TextInput
          id={`${idPrefix}-accepted`}
          label="Khối lượng đạt chuẩn"
          unit="kg"
          required
          disabled={disabled}
          placeholder="9600"
          value={draft.acceptedQty}
          onChange={(event) =>
            onChange({ ...draft, acceptedQty: event.target.value })
          }
        />
        <SelectDropdown
          id={`${idPrefix}-status`}
          label="Trạng thái kết luận"
          required
          disabled={disabled}
          options={[
            { value: "COMPLETE", label: "Đủ cơ sở kết luận (COMPLETE)" },
            {
              value: "INCONCLUSIVE",
              label: "Không kết luận được (INCONCLUSIVE)",
            },
          ]}
          value={draft.measurementStatus}
          onChange={(val) =>
            onChange({
              ...draft,
              measurementStatus:
                val === "INCONCLUSIVE" ? "INCONCLUSIVE" : "COMPLETE",
            })
          }
        />
        <SelectDropdown
          id={`${idPrefix}-coffee-type`}
          label="Loại cà phê thực tế"
          required
          disabled={disabled}
          options={[
            { value: "ROBUSTA", label: "Robusta" },
            { value: "ARABICA", label: "Arabica" },
          ]}
          value={draft.coffeeType}
          onChange={(val) =>
            onChange({
              ...draft,
              coffeeType: val === "ARABICA" ? "ARABICA" : "ROBUSTA",
            })
          }
        />
        <TextInput
          id={`${idPrefix}-moisture`}
          label="Độ ẩm thực tế"
          unit="%"
          required
          disabled={disabled}
          value={draft.moisture}
          onChange={(event) =>
            onChange({ ...draft, moisture: event.target.value })
          }
        />
        <TextInput
          id={`${idPrefix}-foreign`}
          label="Tạp chất thực tế"
          unit="%"
          required
          disabled={disabled}
          value={draft.foreignMatter}
          onChange={(event) =>
            onChange({ ...draft, foreignMatter: event.target.value })
          }
        />
        <TextInput
          id={`${idPrefix}-broken`}
          label="Hạt đen / vỡ thực tế"
          unit="%"
          required
          disabled={disabled}
          value={draft.blackBroken}
          onChange={(event) =>
            onChange({ ...draft, blackBroken: event.target.value })
          }
        />
        <TextInput
          id={`${idPrefix}-determined-at`}
          type="datetime-local"
          label="Thời điểm chốt kết quả (giờ VN)"
          required
          disabled={disabled}
          value={draft.determinedAt}
          onChange={(event) =>
            onChange({ ...draft, determinedAt: event.target.value })
          }
        />
      </div>

      {draft.measurementStatus === "INCONCLUSIVE" && (
        <Textarea
          id={`${idPrefix}-reasons`}
          label="Lý do không kết luận được (mỗi dòng một lý do)"
          required
          disabled={disabled}
          rows={3}
          placeholder="Ví dụ: Lô hàng bị trộn nhiều lô không đồng nhất"
          value={draft.inconclusiveText}
          onChange={(event) =>
            onChange({ ...draft, inconclusiveText: event.target.value })
          }
        />
      )}
    </div>
  )
}
