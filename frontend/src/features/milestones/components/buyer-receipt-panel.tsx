import { Banner } from "@/shared/ui/banner"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SkeletonCard } from "@/shared/ui/skeleton"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { MilestoneDetail } from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import { isDeliveryBlockedByBreach } from "../lib/contest"
import { displayKg } from "../lib/milestone-consent"
import { EvidenceGallery, Panel } from "./milestone-parts"
import { WeighForm } from "./weigh-form"

export function BuyerReceiptPanel({ detail }: { detail: MilestoneDetail }) {
  const declaration = detail.sellerDeclaration!
  const breach = useMilestoneBreachCase(detail)
  const blocked = Boolean(
    breach.data && isDeliveryBlockedByBreach(breach.data, "FAILURE_TO_RECEIVE")
  )
  return (
    <Panel
      title="Ghi nhận cân khi nhận hàng"
      description="Cân lại lô hàng khi dỡ xuống và chụp ảnh cân. Đây là bước 1; xác nhận đúng hoặc báo vấn đề ở bước 2."
    >
      <div className="space-y-2">
        <h3 className="text-sm font-medium">Bên bán đã cân</h3>
        <KeyValueList
          items={[
            {
              label: "Khối lượng bên bán khai",
              value: (
                <span className="font-mono">
                  {displayKg(declaration.sellerDeclaredWeight)} kg
                </span>
              ),
            },
            {
              label: "Thời điểm cân",
              value: vietnamTime(declaration.declaredAt),
            },
          ]}
        />
        <EvidenceGallery
          detail={detail}
          role="SELLER"
          fileIds={[
            declaration.sellerEvidenceFileId,
            declaration.deliveryCertificateFileId,
          ]}
        />
      </div>
      {detail.breachCaseId && breach.isPending ? (
        <SkeletonCard className="h-24" />
      ) : blocked ? (
        <Banner variant="warning">
          Đợt đang có hồ sơ vi phạm chờ kết luận.
        </Banner>
      ) : (
        <WeighForm detail={detail} side="BUYER" />
      )}
    </Panel>
  )
}
