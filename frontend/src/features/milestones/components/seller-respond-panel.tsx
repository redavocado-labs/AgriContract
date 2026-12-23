import { useState } from "react"
import { useActionStatement } from "@/features/consents"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { useToast } from "@/shared/ui/toast"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import {
  respondToMilestoneFlag,
  type MilestoneDetail,
} from "../api/milestones"
import { useConsentHash, useMilestoneCommand } from "../hooks/use-milestone"
import {
  displayKg,
  milestoneConsent,
  milestoneStatementOf,
} from "../lib/milestone-consent"
import { issueTypeLabel } from "../lib/presentation"
import { MilestoneDeltas } from "./delta-rows"
import {
  ConsentCheckbox,
  EvidenceGallery,
  Panel,
  ServerDeadline,
} from "./milestone-parts"

export function SellerRespondPanel({ detail }: { detail: MilestoneDetail }) {
  const toast = useToast()
  const command = useMilestoneCommand(detail, "seller-response")
  const flag = detail.flag!
  const declaration = detail.sellerDeclaration!
  const receipt = detail.buyerReceipt!
  const [accepted, setAccepted] = useState(false)
  const [closed, setClosed] = useState(
    Date.parse(flag.sellerResponseWindowClosesAt) <= Date.now()
  )
  const parts = {
    action: "CONTEST_MILESTONE_FLAG" as const,
    milestoneId: detail.milestone.milestoneId,
    sellerDeclaredWeight: declaration.sellerDeclaredWeight,
    buyerReceivedWeight: receipt.buyerReceivedWeight,
    issueType: flag.issueType,
  }
  const hash = useConsentHash(parts)
  const wanted = milestoneStatementOf(parts.action)
  const statement = useActionStatement(wanted.code, wanted.values)
  async function submit() {
    if (!statement.version) return
    const consent = await milestoneConsent(parts, statement.version)
    const ok = await command.run(JSON.stringify(consent), (key) =>
      respondToMilestoneFlag(
        detail.contractId,
        detail.milestone.milestoneId,
        consent,
        key
      )
    )
    if (ok)
      toast.add({
        title: "Đã phản đối, đợt chuyển sang giám định độc lập",
        type: "success",
      })
  }
  return (
    <Panel
      title="Phản hồi báo vấn đề của bên mua"
      description={`Bên mua báo ${issueTypeLabel[flag.issueType].toLowerCase()} lúc ${vietnamTime(flag.flaggedAt)}.`}
    >
      <ServerDeadline
        label="Hạn phản hồi"
        closesAt={flag.sellerResponseWindowClosesAt}
        onExpire={() => setClosed(true)}
      />
      <Banner variant="warning">
        {flag.issueType === "QUANTITY"
          ? `Nếu bạn không phản hồi trước hạn, đợt tất toán theo số bên mua cân (${displayKg(receipt.buyerReceivedWeight)} kg) và bạn chịu toàn bộ hao hụt.`
          : "Nếu bạn không phản hồi trước hạn, hệ thống vẫn tự chuyển đợt sang giám định độc lập. Bạn không bị coi là thua chỉ vì im lặng."}
      </Banner>
      <MilestoneDeltas
        committed={detail.milestone.committedQuantity}
        seller={declaration.sellerDeclaredWeight}
        buyer={receipt.buyerReceivedWeight}
      />
      <div className="space-y-2">
        <h3 className="text-sm font-medium">Ảnh bên mua gửi</h3>
        <EvidenceGallery
          detail={detail}
          role="BUYER"
          fileIds={[
            receipt.buyerEvidenceFileId,
            receipt.deliveryCertificateFileId,
          ]}
        />
      </div>
      {closed ? (
        <Banner variant="info">
          Đã hết hạn phản hồi. Tải lại để xem kết quả xử lý.
        </Banner>
      ) : (
        <>
          <div className="space-y-1 rounded-md border border-border bg-page-bg p-4">
            <p className="text-sm font-medium">
              Phản đối và yêu cầu giám định Level 1.5
            </p>
            <p className="text-sm text-text-secondary">
              Đơn vị giám định độc lập kiểm tra lô hàng. Kết quả giám định là
              căn cứ tất toán; bên không được kết quả ủng hộ được ghi nhận là
              bên chịu phí giám định (AgriContract không thu phí này). Tiền đợt vẫn được giữ trong thời gian này.
            </p>
          </div>
          <ConsentCheckbox
            statement={statement}
            hash={hash}
            checked={accepted}
            onChange={setAccepted}
            disabled={command.busy}
          />
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
          <Button
            className="w-full sm:w-auto"
            disabled={
              !accepted || !hash || !statement.version || command.busy
            }
            onClick={() => void submit()}
          >
            {command.busy ? "Đang gửi…" : "Phản đối và yêu cầu giám định"}
          </Button>
        </>
      )}
    </Panel>
  )
}
