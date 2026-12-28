import { formatHectares } from "@/features/plots"
import { Link } from "react-router-dom"

import { provinceNameByCode, useProvinces } from "@/features/listings"
import { Banner } from "@/shared/ui/banner"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { PlotRegistryItem } from "../api/catalog"

export interface CreateListingPlotsSectionProps {
  eligiblePlots: PlotRegistryItem[]
  selectedPlots: string[]
  onTogglePlot: (id: string) => void
  busy: boolean
}

export function CreateListingPlotsSection({
  eligiblePlots,
  selectedPlots,
  onTogglePlot,
  busy,
}: CreateListingPlotsSectionProps) {
  const provincesQuery = useProvinces()
  return (
    <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-h3 font-bold text-text-primary">
          3. Chọn lô đất nguồn gốc
        </h2>
        <Link
          to="/seller/plots"
          className="text-caption font-medium text-primary hover:underline"
        >
          Quản lý lô đất
        </Link>
      </div>

      {eligiblePlots.length === 0 ? (
        <Banner variant="warning">
          Bạn chưa có lô đất nào đã hoàn tất kiểm tra nền rừng. Hãy đăng ký lô
          đất trước khi tạo tin bán.
        </Banner>
      ) : (
        <ul className="divide-y divide-border-soft rounded-md border border-border-soft">
          {eligiblePlots.map((plot) => {
            const checked = selectedPlots.includes(plot.registryEntryId)
            return (
              <li key={plot.registryEntryId}>
                <label className="flex cursor-pointer items-center justify-between gap-3 px-4 py-3 hover:bg-surface-muted">
                  <span className="flex items-center gap-3">
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => onTogglePlot(plot.registryEntryId)}
                      disabled={busy}
                      className="size-4 accent-primary"
                    />
                    <span>
                      <span className="block text-meta font-medium text-text-primary">
                        {plot.householdLabel}
                      </span>
                      <span className="block text-caption text-text-secondary">
                        {`${provinceNameByCode(provincesQuery.data, plot.declaredProvince)} · ${formatHectares(plot.areaHectares ?? null)}`}
                      </span>
                    </span>
                  </span>
                  <StatusBadge
                    variant={
                      plot.geoRiskLevel === "LOW_RISK"
                        ? "success"
                        : plot.geoRiskLevel === "HIGH_RISK"
                          ? "danger"
                          : "warning"
                    }
                  >
                    {plot.geoRiskLevel === "LOW_RISK"
                      ? "Đạt sàng lọc rừng"
                      : plot.geoRiskLevel === "HIGH_RISK"
                        ? "Rủi ro rừng cao"
                        : "Cần xác minh"}
                  </StatusBadge>
                </label>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
