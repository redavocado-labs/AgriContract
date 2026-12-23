import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import type { MilestoneDetail } from "../api/milestones"
import type { ActionStatement } from "@/features/consents"
import { displayKg } from "../lib/milestone-consent"
import { ConsentCheckbox, EvidenceGallery } from "./milestone-parts"

export function WeighReviewStep({
  detail,
  side,
  isCorrection,
  weight,
  photoFileId,
  certificateFileId,
  statement,
  hash,
  accepted,
  onAcceptedChange,
  busy,
  error,
  onEdit,
  onSubmit,
}: {
  detail: MilestoneDetail
  side: "SELLER" | "BUYER"
  isCorrection: boolean
  weight: string
  photoFileId?: string | null
  certificateFileId?: string | null
  statement: ActionStatement
  hash: string | null
  accepted: boolean
  onAcceptedChange: (accepted: boolean) => void
  busy: boolean
  error: string
  onEdit: () => void
  onSubmit: () => void
}) {
  return (
    <div className="space-y-4">
      <KeyValueList
        items={[
          {
            label: "Khối lượng",
            value: <span className="font-mono">{displayKg(weight)} kg</span>,
          },
          { label: "Ảnh cân hàng", value: "Đã kiểm tra, sẵn sàng" },
          {
            label: "Phiếu giao hàng",
            value: certificateFileId
              ? "Đã kiểm tra, sẵn sàng"
              : "Không đính kèm",
          },
        ]}
      />
      <EvidenceGallery
        detail={detail}
        role={side}
        fileIds={[photoFileId, certificateFileId]}
      />
      <Banner variant={side === "SELLER" ? "info" : "warning"}>
        {side === "SELLER"
          ? "Sau khi gửi, bạn còn sửa được trong 1 tiếng tính từ lần khai đầu, miễn là bên mua chưa ghi nhận cân."
          : "Số cân nhận hàng không sửa được sau khi gửi. Nếu có sai lệch, bạn báo vấn đề ở bước sau."}
      </Banner>
      <ConsentCheckbox
        statement={statement}
        hash={hash}
        checked={accepted}
        onChange={onAcceptedChange}
        disabled={busy}
      />
      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}
      <div className="flex flex-col-reverse gap-3 sm:flex-row">
        <Button
          variant="outline"
          className="w-full sm:w-auto"
          disabled={busy}
          onClick={onEdit}
        >
          Sửa lại
        </Button>
        <Button
          className="w-full sm:w-auto"
          disabled={!accepted || !hash || !statement.version || busy}
          onClick={onSubmit}
        >
          {busy
            ? "Đang gửi…"
            : side === "SELLER"
              ? isCorrection
                ? "Gửi số cân đã sửa"
                : "Xác nhận đã cân"
              : "Ghi nhận cân nhận hàng"}
        </Button>
      </div>
    </div>
  )
}
