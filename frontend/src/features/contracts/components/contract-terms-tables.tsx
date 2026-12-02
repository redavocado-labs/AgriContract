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
        <table className="w-full border-collapse text-left text-meta">
          <thead>
            <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
              <th className="px-4 py-3 font-semibold">Đợt</th>
              <th className="px-4 py-3 font-semibold">Khối lượng</th>
              <th className="px-4 py-3 font-semibold">Ngày giao dự kiến</th>
              <th className="px-4 py-3 font-semibold">Gia hạn</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-soft">
            {schedule.map((raw, idx) => {
              const row = asRecord(raw)
              return (
                <tr key={String(row?.milestoneIndex ?? idx)}>
                  <td className="px-4 py-3 font-semibold text-text-primary">
                    Đợt {String(row?.milestoneIndex ?? idx + 1)}
                  </td>
                  <td className="px-4 py-3 tabular-nums text-text-primary">
                    {formatNumberKg(row?.committedQuantity)}
                  </td>
                  <td className="px-4 py-3 tabular-nums text-text-secondary">
                    {typeof row?.expectedDeliveryDate === "string"
                      ? vietnamTime(row.expectedDeliveryDate)
                      : "—"}
                  </td>
                  <td className="px-4 py-3 text-text-secondary">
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
        <table className="w-full border-collapse text-left text-meta">
          <thead>
            <tr className="border-b border-border-soft bg-surface-subtle text-caption text-text-secondary">
              <th className="px-4 py-3 font-semibold">Chỉ tiêu</th>
              <th className="px-4 py-3 font-semibold">Cam kết</th>
              <th className="px-4 py-3 font-semibold">Dung sai</th>
              <th className="px-4 py-3 font-semibold">Ngưỡng phạt</th>
              <th className="px-4 py-3 font-semibold">Từ chối</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-soft">
            {QUALITY_METRICS.map(({ key, label }) => {
              const dev = asRecord(deviationPolicy?.[key])
              return (
                <tr key={key}>
                  <td className="px-4 py-3 font-semibold text-text-primary">
                    {label}
                  </td>
                  <td className="px-4 py-3 font-semibold tabular-nums text-primary">
                    {formatPercentDirect(committedSpec?.[key])}
                  </td>
                  <td className="px-4 py-3 tabular-nums text-text-secondary">
                    {formatPercentDirect(dev?.tolerance)}
                  </td>
                  <td className="px-4 py-3 tabular-nums text-text-secondary">
                    {formatPercentDirect(dev?.penalty)}
                  </td>
                  <td className="px-4 py-3 tabular-nums text-danger">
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
