import { BottomSheet } from "@/shared/ui/bottom-sheet"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { ProvinceSelect } from "./province-select"

const SCORE_OPTIONS = ["80", "85", "90"]

interface MarketplaceFilterSheetProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  signedIn: boolean
  province: string
  score: string
  activeFilterCount: number
  onProvinceChange: (province: string) => void
  onScoreChange: (score: string) => void
  onClearAll: () => void
}

export function MarketplaceFilterSheet({
  open,
  onOpenChange,
  signedIn,
  province,
  score,
  activeFilterCount,
  onProvinceChange,
  onScoreChange,
  onClearAll,
}: MarketplaceFilterSheetProps) {
  return (
    <BottomSheet
      open={open}
      onOpenChange={onOpenChange}
      title="Lọc nguồn hàng"
      description="Lọc theo tỉnh vùng trồng và mức điểm uy tín tối thiểu của bên bán."
    >
      <div className="space-y-4">
        <ProvinceSelect
          id="marketplace-province"
          label="Tỉnh vùng trồng"
          value={province || "ALL"}
          includeAllOption
          onChange={(next) => onProvinceChange(next === "ALL" ? "" : next)}
        />
        {signedIn ? (
          <SelectDropdown
            id="marketplace-score"
            label="Điểm uy tín tối thiểu"
            value={score || "ALL"}
            options={[
              { value: "ALL", label: "Tất cả" },
              ...SCORE_OPTIONS.map((value) => ({
                value,
                label: `Từ ${value} điểm trở lên`,
              })),
            ]}
            onChange={(value) =>
              onScoreChange(value === "ALL" ? "" : (value ?? ""))
            }
          />
        ) : null}
        <div className="flex justify-end gap-2 pt-2">
          {activeFilterCount > 0 ? (
            <Button variant="outline" onClick={onClearAll}>
              <span>Xoá lọc</span>
            </Button>
          ) : null}
          <Button onClick={() => onOpenChange(false)}>
            <span>Áp dụng</span>
          </Button>
        </div>
      </div>
    </BottomSheet>
  )
}
