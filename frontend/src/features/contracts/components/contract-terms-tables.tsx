import type { Fields } from "../types/contract"
import { vietnamTime } from "../types/presentation"
import {
  asRecord,
  formatDays,
  formatNumberKg,
  formatPercentDirect,
} from "./contract-terms-formatters"

const QUALITY_METRICS = [
  { key: "moisturePercent", label: "Độ ẩm" },
  { key: "foreignMatterPercent", label: "Tạp chất" },
  { key: "blackBrokenBeansPercent", label: "Hạt đen vỡ" },
]

export function ContractScheduleTable({ schedule }: { schedule: unknown[] }) {
  if (schedule.length === 0) return null
  return (
    <div className="space-y-3">
      <h2 className="text-h2 font-bold text-text-primary">
        Lịch giao hàng cam kết ({schedule.length} đợt)
      </h2>
      <div className="overflow-x-auto rounded-lg border border-border bg-surface">
        <table className="w-full border-collapse text-left text-meta max-sm:block">
          <thead className="max-sm:hidden">
            <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
              <th className="px-4 py-3 font-semibold">Đợt</th>
              <th className="px-4 py-3 font-semibold">Khối lượng</th>
              <th className="px-4 py-3 font-semibold">Ngày giao dự kiến</th>
              <th className="px-4 py-3 font-semibold">Gia hạn</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-soft max-sm:block">
            {schedule.map((raw, idx) => {
              const row = asRecord(raw)
              return (
                <tr key={String(row?.milestoneIndex ?? idx)} className="max-sm:grid max-sm:grid-cols-2 max-sm:gap-x-4 max-sm:gap-y-2 max-sm:px-4 max-sm:py-3">
                  <td className="px-4 py-3 font-semibold text-text-primary max-sm:col-span-2 max-sm:p-0">
                    Đợt {String(row?.milestoneIndex ?? idx + 1)}
                  </td>
                  <td data-label="Khối lượng" className="px-4 py-3 tabular-nums text-text-primary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatNumberKg(row?.committedQuantity)}
                  </td>
                  <td data-label="Ngày giao dự kiến" className="px-4 py-3 tabular-nums text-text-secondary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {typeof row?.expectedDeliveryDate === "string"
                      ? vietnamTime(row.expectedDeliveryDate)
                      : "—"}
                  </td>
                  <td data-label="Gia hạn" className="px-4 py-3 text-text-secondary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatDays(row?.graceDays, true)}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </div>
  )
}

export function ContractQualityTable({
  committedSpec,
  deviationPolicy,
}: {
  committedSpec: Fields | null
  deviationPolicy: Fields | null
}) {
  if (!committedSpec && !deviationPolicy) return null
  return (
    <div className="space-y-3">
      <h2 className="text-h2 font-bold text-text-primary">
        Tiêu chuẩn chất lượng &amp; sai lệch
      </h2>
      <div className="overflow-x-auto rounded-lg border border-border bg-surface">
        <table className="w-full border-collapse text-left text-meta max-sm:block">
          <thead className="max-sm:hidden">
            <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
              <th className="px-4 py-3 font-semibold">Chỉ tiêu</th>
              <th className="px-4 py-3 font-semibold">Cam kết</th>
              <th className="px-4 py-3 font-semibold">Dung sai</th>
              <th className="px-4 py-3 font-semibold">Ngưỡng phạt</th>
              <th className="px-4 py-3 font-semibold">Từ chối</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-soft max-sm:block">
            {QUALITY_METRICS.map(({ key, label }) => {
              const dev = asRecord(deviationPolicy?.[key])
              return (
                <tr key={key} className="max-sm:grid max-sm:grid-cols-2 max-sm:gap-x-4 max-sm:gap-y-2 max-sm:px-4 max-sm:py-3">
                  <td className="px-4 py-3 font-semibold text-text-primary max-sm:col-span-2 max-sm:p-0">
                    {label}
                  </td>
                  <td data-label="Cam kết" className="px-4 py-3 font-semibold tabular-nums text-primary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatPercentDirect(committedSpec?.[key])}
                  </td>
                  <td data-label="Dung sai" className="px-4 py-3 tabular-nums text-text-secondary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatPercentDirect(dev?.tolerance)}
                  </td>
                  <td data-label="Ngưỡng phạt" className="px-4 py-3 tabular-nums text-text-secondary max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatPercentDirect(dev?.penalty)}
                  </td>
                  <td data-label="Từ chối" className="px-4 py-3 tabular-nums text-danger max-sm:p-0 max-sm:text-left max-sm:before:block max-sm:before:text-caption max-sm:before:font-normal max-sm:before:text-text-muted max-sm:before:content-[attr(data-label)]">
                    {formatPercentDirect(dev?.reject)}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </div>
  )
}
