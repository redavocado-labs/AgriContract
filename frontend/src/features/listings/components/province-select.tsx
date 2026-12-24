import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { useProvinces } from "../hooks/use-provinces"

interface ProvinceSelectProps {
  id: string
  label: string
  value: string
  onChange: (code: string) => void
  includeAllOption?: boolean
  allOptionLabel?: string
  disabled?: boolean
}

export function ProvinceSelect({
  id,
  label,
  value,
  onChange,
  includeAllOption = false,
  allOptionLabel = "Tất cả tỉnh thành",
  disabled = false,
}: ProvinceSelectProps) {
  const query = useProvinces()

  if (query.isPending) {
    return (
      <div className="space-y-1.5">
        <span className="text-caption text-text-primary">{label}</span>
        <Skeleton className="h-11" />
      </div>
    )
  }

  if (query.isError) {
    return (
      <div className="space-y-1.5">
        <span className="text-caption text-text-primary">{label}</span>
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>Không tải được danh sách tỉnh thành.</span>
            <Button
              type="button"
              variant="outline"
              onClick={() => void query.refetch()}
            >
              <span>Thử lại</span>
            </Button>
          </div>
        </Banner>
      </div>
    )
  }

  const options = [
    ...(includeAllOption ? [{ value: "ALL", label: allOptionLabel }] : []),
    ...query.data.map((province) => ({
      value: province.code,
      label: province.name,
    })),
  ]

  return (
    <SelectDropdown
      id={id}
      label={label}
      value={value}
      disabled={disabled}
      options={options}
      onChange={(next) => {
        if (next) onChange(next)
      }}
    />
  )
}
