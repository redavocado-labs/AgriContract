import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts"

import { cn } from "@/shared/lib/utils"
import type { ChartPoint } from "@/shared/ui/line-chart-card"

interface BarChartSeries {
  dataKey: string
  name: string
  color: string
}

type BarChartRow = { label: string } & Record<string, string | number>

interface BarChartCardProps {
  title: string
  description?: string
  data: readonly (ChartPoint | BarChartRow)[]
  /** Optional multi-series bars; when omitted, renders a single "value" bar. */
  series?: BarChartSeries[]
  averageValue?: number
  /** Cột có value vượt ngưỡng này tô màu warning thay vì primary. */
  thresholdValue?: number
  /** Nhãn cột cần tô nổi màu warning (chế độ 1 cột). */
  highlightLabels?: string[]
  valueFormatter?: (value: number) => string
  yAxisWidth?: number
  height?: number
  className?: string
  "aria-label"?: string
}

function BarChartCard({
  title,
  description,
  data,
  series,
  averageValue,
  thresholdValue,
  highlightLabels,
  valueFormatter,
  yAxisWidth = 40,
  height = 240,
  className,
  "aria-label": ariaLabel,
}: BarChartCardProps) {
  const formatVal = (val: unknown) => {
    const num = typeof val === "number" ? val : Number(val)
    if (Number.isNaN(num)) return String(val ?? "")
    return valueFormatter ? valueFormatter(num) : num.toLocaleString("vi-VN")
  }

  return (
    <div
      role={ariaLabel ? "group" : undefined}
      aria-label={ariaLabel}
      className={cn("rounded-md border-[0.5px] border-border bg-surface px-5 py-5", className)}
    >
      <div className="mb-1 text-body-sm font-medium text-text-primary">{title}</div>
      {description ? <div className="mb-3.5 text-caption text-text-secondary">{description}</div> : null}
      <ResponsiveContainer width="100%" height={height} initialDimension={{ width: 640, height }}>
        <BarChart data={data as BarChartRow[]} margin={{ top: 8, right: 12, left: 0, bottom: 0 }}>
          <CartesianGrid vertical={false} stroke="var(--color-surface-muted)" />
          <XAxis
            dataKey="label"
            tick={{ fontSize: 12, fill: "var(--color-text-secondary)" }}
            axisLine={{ stroke: "var(--color-border)" }}
            tickLine={false}
          />
          <YAxis
            tick={{ fontSize: 11, fill: "var(--color-text-muted)" }}
            axisLine={false}
            tickLine={false}
            width={yAxisWidth}
            tickFormatter={(v) => (valueFormatter ? valueFormatter(Number(v)) : Number(v).toLocaleString("vi-VN"))}
          />
          {averageValue !== undefined ? (
            <ReferenceLine y={averageValue} stroke="var(--color-text-muted)" strokeDasharray="4 4" />
          ) : null}
          <Tooltip
            formatter={(val, name) => [formatVal(val), series ? String(name) : "Giá trị"]}
            contentStyle={{
              fontSize: 12,
              borderRadius: 8,
              border: "0.5px solid var(--color-border)",
              backgroundColor: "var(--color-surface)",
            }}
          />
          {series ? <Legend wrapperStyle={{ fontSize: 12 }} /> : null}
          {series ? (
            series.map((item) => (
              <Bar
                key={item.dataKey}
                dataKey={item.dataKey}
                name={item.name}
                fill={item.color}
                radius={[4, 4, 0, 0]}
              />
            ))
          ) : (
            <Bar dataKey="value" radius={[4, 4, 0, 0]}>
              {(data as ChartPoint[]).map((point) => {
                const warn =
                  (highlightLabels && highlightLabels.includes(point.label)) ||
                  (thresholdValue !== undefined && point.value > thresholdValue)
                return (
                  <Cell
                    key={point.label}
                    fill={warn ? "var(--color-warning)" : "var(--color-primary)"}
                  />
                )
              })}
            </Bar>
          )}
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

export { BarChartCard }
export type { BarChartRow, BarChartSeries }
