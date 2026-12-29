import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SkeletonText } from "@/shared/ui/skeleton"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import type { MilestoneDetail } from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import { isDeliveryBlockedByBreach } from "../lib/contest"
import { MilestoneDeltas } from "./delta-rows"
import { EvidenceGallery, Panel, ServerDeadline } from "./milestone-parts"
import { WeighForm } from "./weigh-form"

export function SellerWeighPanel({ detail }: { detail: MilestoneDetail }) {
  const m = detail.milestone
  const breach = useMilestoneBreachCase(detail)
  const late =
    Date.parse(`${m.effectiveDeliveryDeadline}T23:59:59.999+07:00`) < Date.now()
  if (detail.breachCaseId && breach.isPending) {
    return (
      <Panel title="Cân hàng trước khi xe chạy">
        <SkeletonText className="h-32" />
      </Panel>
    )
  }
  const blocked = Boolean(
    breach.data && isDeliveryBlockedByBreach(breach.data, "NON_DELIVERY")
  )
  return (
    <Panel
      title="Cân hàng trước khi xe chạy"
      description="Nhập số cân thật và chụp ảnh cân. Bên mua sẽ thấy số này khi nhận hàng."
    >
      {blocked ? (
        <Banner variant="warning">
          Đợt đang có hồ sơ vi phạm chờ kết luận.
        </Banner>
      ) : (
        <>
          {late && (
            <Banner variant="warning">
              Đã quá hạn giao {vietnamTime(m.effectiveDeliveryDeadline)}. Bạn vẫn
              cân và giao được khi bên mua chưa báo quá hạn; thời điểm cân thật được
              lưu lại.
            </Banner>
          )}
          <WeighForm detail={detail} side="SELLER" />
        </>
      )}
    </Panel>
  )
}

export function SellerCorrectionPanel({ detail }: { detail: MilestoneDetail }) {
  const declaration = detail.sellerDeclaration!
  const [editing, setEditing] = useState(false)
  const [closed, setClosed] = useState(
    Date.parse(declaration.correctionWindowClosesAt) <= Date.now()
  )
  return (
    <Panel
      title="Đã cân, đang vận chuyển"
      description={`Lần khai thứ ${declaration.declarationNumber} lúc ${vietnamTime(declaration.declaredAt)}.`}
    >
      <ServerDeadline
        label="Còn sửa được số cân"
        closesAt={declaration.correctionWindowClosesAt}
        onExpire={() => {
          setClosed(true)
          setEditing(false)
        }}
      />
      {editing && !closed ? (
        <WeighForm
          detail={detail}
          side="SELLER"
          initial={{
            weight: declaration.sellerDeclaredWeight,
            evidence: declaration.sellerEvidenceFileId,
            certificate: declaration.deliveryCertificateFileId,
          }}
        />
      ) : (
        <>
          <MilestoneDeltas
            committed={detail.milestone.committedQuantity}
            seller={declaration.sellerDeclaredWeight}
          />
          <EvidenceGallery
            detail={detail}
            role="SELLER"
            fileIds={[
              declaration.sellerEvidenceFileId,
              declaration.deliveryCertificateFileId,
            ]}
          />
          {closed ? (
            <p className="text-sm text-text-secondary">
              Đã hết thời gian sửa. Số cân này là số chính thức của bên bán.
            </p>
          ) : (
            <Button
              variant="outline"
              className="w-full sm:w-auto"
              onClick={() => setEditing(true)}
            >
              Sửa số cân
            </Button>
          )}
        </>
      )}
    </Panel>
  )
}
