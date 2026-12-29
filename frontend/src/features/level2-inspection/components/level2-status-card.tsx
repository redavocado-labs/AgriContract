import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useLevel2InspectionStatus } from "../hooks/use-level2-intake"
import {
  formatLevel2StatusHeadline,
  LEVEL2_COMMISSION_STATUS_LABEL,
  LEVEL2_COMMISSION_STATUS_VARIANT,
  level2PartyNote,
} from "../lib/level2-status"

/**
 * Read-only Level 2 commission progress card for BUYER, SELLER and ARBITRATOR.
 */
export function Level2StatusCard({
  contractId,
  milestoneId,
  fallbackOrg,
  showPartyNote = true,
  enabled = true,
}: {
  contractId: string
  milestoneId: string
  fallbackOrg?: string | null
  showPartyNote?: boolean
  enabled?: boolean
}) {
  const query = useLevel2InspectionStatus(contractId, milestoneId, enabled)
  if (!enabled) return null
  if (query.isPending) return <SkeletonCard className="h-24" />
  if (query.isError) return null

  const data = query.data
  const org = data?.org ?? fallbackOrg
  if (!data && !org) return null

  return (
    <div className="space-y-3 rounded-md border border-border bg-page-bg p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-medium text-text-primary">
          {data?.status === "CONFIRMED"
            ? `Giám định cấp 2 – ${org ?? "Tổ chức quốc tế"}`
            : `Đang giám định cấp 2 – ${org ?? "Tổ chức quốc tế"}`}
        </p>
        {data && (
          <StatusBadge variant={LEVEL2_COMMISSION_STATUS_VARIANT[data.status]}>
            {LEVEL2_COMMISSION_STATUS_LABEL[data.status]}
          </StatusBadge>
        )}
      </div>

      {data && (
        <>
          {data.status !== "CONFIRMED" && (
            <Banner variant="info">{formatLevel2StatusHeadline(data)}</Banner>
          )}
          <KeyValueList
            items={[
              {
                label: "Thời điểm gửi yêu cầu",
                value: vietnamTime(data.requestedAt),
              },
              {
                label: "Hạn dự kiến hoàn tất",
                value: vietnamTime(data.reportDueAt),
              },
              ...(data.caseId
                ? [
                    {
                      label: "Mã hồ sơ tổ chức",
                      value: (
                        <span className="font-mono text-xs">{data.caseId}</span>
                      ),
                    },
                  ]
                : []),
              ...(data.confirmedAt
                ? [
                    {
                      label: "Thời điểm xác nhận báo cáo",
                      value: vietnamTime(data.confirmedAt),
                    },
                  ]
                : []),
            ]}
          />
          {showPartyNote && (
            <p className="text-xs text-text-secondary">
              {level2PartyNote(data.org)}
            </p>
          )}
        </>
      )}
    </div>
  )
}
