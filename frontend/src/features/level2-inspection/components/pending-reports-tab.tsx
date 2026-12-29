import { useState } from "react"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { EmptyState } from "@/shared/ui/empty-state"
import { QueueListWithPanel } from "@/shared/ui/queue-list-with-panel"
import { RecordCard } from "@/shared/ui/record-card"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  useLevel2Commissions,
  usePendingLevel2Reports,
} from "../hooks/use-level2-intake"
import { level2ErrorMessage } from "../lib/errors"
import { selectableManualCommissions } from "../lib/level2-status"
import { PendingReportDetail } from "./pending-report-detail"
import { SpfDkimBadge } from "./spf-dkim-badge"

export function PendingReportsTab() {
  const reports = usePendingLevel2Reports(true)
  const commissions = useLevel2Commissions(undefined, true)
  const [selectedId, setSelectedId] = useState<string | null>(null)

  if (reports.isPending) return <SkeletonPanel className="h-72" />
  if (reports.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void reports.refetch()}
      >
        {level2ErrorMessage(reports.error)}
      </Banner>
    )

  const items = reports.data ?? []
  if (items.length === 0)
    return (
      <EmptyState
        title="Không có báo cáo cấp 2 chờ duyệt"
        description="Khi có email đính kèm báo cáo từ tổ chức giám định, báo cáo sẽ hiện ở đây để đối chiếu và duyệt."
      />
    )

  const active =
    items.find((item) => item.reportId === selectedId) ?? items[0]!
  const selectable = selectableManualCommissions(commissions.data ?? [])

  const detailNode = (
    <PendingReportDetail
      key={active.reportId}
      report={active}
      allCommissions={commissions.data ?? []}
      selectableCommissions={selectable}
    />
  )

  return (
    <div className="space-y-4">
      <QueueListWithPanel
        className="hidden lg:grid"
        items={items.map((item) => ({
          key: item.reportId,
          title: item.subject || "(Không có tiêu đề)",
          subtitle: `${item.senderDomain} · ${vietnamTime(item.receivedAt).replace(" (giờ Việt Nam)", "")}`,
          badge: (
            <div className="mt-1 flex flex-wrap gap-1.5">
              <SpfDkimBadge result={item.spfDkimResult} />
              <StatusBadge variant={item.commissionId ? "success" : "warning"}>
                {item.commissionId ? "Đã khớp hồ sơ" : "Chưa khớp hồ sơ"}
              </StatusBadge>
            </div>
          ),
        }))}
        activeKey={active.reportId}
        onSelect={setSelectedId}
        detail={detailNode}
      />

      <div className="space-y-3 lg:hidden">
        {items.map((item) => (
          <RecordCard
            key={item.reportId}
            code={item.subject || "(Không có tiêu đề)"}
            subtitle={`${item.senderDomain} · ${vietnamTime(item.receivedAt)}`}
            badge={
              <StatusBadge variant={item.commissionId ? "success" : "warning"}>
                {item.commissionId ? "Đã khớp hồ sơ" : "Chưa khớp hồ sơ"}
              </StatusBadge>
            }
            chevron
            onClick={() => setSelectedId(item.reportId)}
          />
        ))}
        <div className="rounded-md border border-border bg-surface p-4">
          {detailNode}
        </div>
      </div>
    </div>
  )
}
