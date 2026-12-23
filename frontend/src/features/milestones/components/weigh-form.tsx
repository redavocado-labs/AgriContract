import { useState } from "react"
import { useActionStatement } from "@/features/consents"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  recordBuyerReceipt,
  recordSellerWeighed,
  type MilestoneDetail,
} from "../api/milestones"
import {
  useConsentHash,
  useEvidenceSlot,
  useMilestoneCommand,
} from "../hooks/use-milestone"
import {
  displayKg,
  milestoneConsent,
  milestoneStatementOf,
} from "../lib/milestone-consent"
import { MilestoneDeltas } from "./delta-rows"
import { WeighReviewStep } from "./weigh-review-step"

const WEIGHT = /^\d{1,7}(\.\d{1,3})?$/
function weightError(value: string) {
  if (!value.trim()) return "Nhập số kg trên phiếu cân."
  if (!WEIGHT.test(value.trim()))
    return "Nhập số kg, tối đa 3 chữ số thập phân (vd 9700,5 nhập 9700.5)."
  const number = Number(value)
  if (number <= 0) return "Khối lượng phải lớn hơn 0."
  if (number > 1_000_000) return "Tối đa 1.000.000 kg mỗi đợt."
  return ""
}

/**
 * Weight + photos + consent with a review step (D75). Shared by the seller
 * declaration (and its correction) and the buyer receipt step 1.
 */
export function WeighForm({
  detail,
  side,
  initial,
}: {
  detail: MilestoneDetail
  side: "SELLER" | "BUYER"
  initial?: { weight: number; evidence: string; certificate: string | null }
}) {
  const toast = useToast()
  const command = useMilestoneCommand(
    detail,
    side === "SELLER" ? "seller-weigh" : "buyer-receipt"
  )
  const photo = useEvidenceSlot(detail, initial?.evidence)
  const certificate = useEvidenceSlot(detail, initial?.certificate)
  const [weight, setWeight] = useState(initial ? String(initial.weight) : "")
  const [touched, setTouched] = useState(false)
  const [review, setReview] = useState(false)
  const [accepted, setAccepted] = useState(false)
  const m = detail.milestone
  const error = weightError(weight)
  const sameFile = !!photo.fileId && photo.fileId === certificate.fileId
  const action =
    side === "SELLER" ? "DECLARE_SELLER_WEIGHT" : "RECORD_BUYER_RECEIPT"
  const certificateUnready = !!certificate.item && !certificate.fileId
  const parts =
    review && !error && photo.fileId && !certificateUnready
      ? side === "SELLER"
        ? {
            action: "DECLARE_SELLER_WEIGHT" as const,
            milestoneId: m.milestoneId,
            sellerDeclaredWeight: weight.trim(),
            sellerEvidenceFileId: photo.fileId,
            deliveryCertificateFileId: certificate.fileId ?? null,
          }
        : {
            action: "RECORD_BUYER_RECEIPT" as const,
            milestoneId: m.milestoneId,
            buyerReceivedWeight: weight.trim(),
            buyerEvidenceFileId: photo.fileId,
            deliveryCertificateFileId: certificate.fileId ?? null,
          }
      : null
  const hash = useConsentHash(parts)
  const wanted = parts && milestoneStatementOf(action, { x: weight.trim() })
  const statement = useActionStatement(wanted?.code ?? null, wanted?.values)
  const waiting = photo.pending || certificate.pending
  const canReview =
    !error && !!photo.fileId && !waiting && !sameFile && !certificateUnready
  async function submit() {
    if (!parts || !accepted || !statement.version) return
    const consent = await milestoneConsent(parts, statement.version)
    const body = {
      ...(side === "SELLER"
        ? {
            sellerDeclaredWeight: Number(weight),
            sellerEvidenceFileId: photo.fileId!,
          }
        : {
            buyerReceivedWeight: Number(weight),
            buyerEvidenceFileId: photo.fileId!,
          }),
      ...(certificate.fileId
        ? { deliveryCertificateFileId: certificate.fileId }
        : {}),
      consent,
    }
    const ok = await command.run(JSON.stringify(body), (key) =>
      side === "SELLER"
        ? recordSellerWeighed(
            detail.contractId,
            m.milestoneId,
            body as Parameters<typeof recordSellerWeighed>[2],
            key
          )
        : recordBuyerReceipt(
            detail.contractId,
            m.milestoneId,
            body as Parameters<typeof recordBuyerReceipt>[2],
            key
          )
    )
    if (ok) {
      setReview(false)
      setAccepted(false)
      toast.add({
        title:
          side === "SELLER"
            ? initial
              ? "Đã cập nhật số cân"
              : "Đã gửi số cân cho bên mua"
            : "Đã ghi nhận cân nhận hàng",
        type: "success",
      })
    }
  }
  const sellerKg = detail.sellerDeclaration?.sellerDeclaredWeight
  return (
    <div className="space-y-5">
      {!review ? (
        <>
          <div className="grid gap-4 md:grid-cols-2">
            <TextInput
              id={`${side}-weight`}
              label={
                side === "SELLER"
                  ? "Khối lượng cân được"
                  : "Khối lượng bạn cân lại"
              }
              required
              unit="kg"
              inputMode="decimal"
              value={weight}
              onChange={(event) =>
                setWeight(event.target.value.replace(",", "."))
              }
              onBlur={() => setTouched(true)}
              error={touched ? error : undefined}
              hint={
                side === "SELLER"
                  ? `Cam kết ${displayKg(m.committedQuantity)} kg. Ghi đúng số trên phiếu cân, kể cả khi nhiều hơn cam kết.`
                  : `Bên bán khai ${displayKg(sellerKg ?? 0)} kg.`
              }
            />
          </div>
          {!error && (
            <MilestoneDeltas
              committed={m.committedQuantity}
              seller={side === "SELLER" ? Number(weight) : sellerKg}
              buyer={side === "BUYER" ? Number(weight) : null}
            />
          )}
          <div className="grid gap-4 md:grid-cols-2">
            <EvidenceUploader
              id={`${side}-photo`}
              label="Ảnh cân hàng"
              required
              disabled={photo.uploading}
              value={photo.item}
              onSelect={photo.select}
              hint="Chụp rõ màn hình cân và lô hàng. Ảnh được kiểm tra an toàn trước khi dùng làm bằng chứng."
            />
            <div className="space-y-2">
              <EvidenceUploader
                id={`${side}-certificate`}
                label="Phiếu giao hàng (không bắt buộc)"
                disabled={certificate.uploading}
                value={certificate.item}
                onSelect={certificate.select}
                error={
                  sameFile
                    ? "Phiếu giao hàng phải là tệp khác ảnh cân."
                    : undefined
                }
                hint="Phiếu xuất kho hoặc biên bản giao nhận, chỉ dùng làm bằng chứng."
              />
              {certificate.item && !certificate.uploading && (
                <Button
                  type="button"
                  variant="ghost"
                  onClick={certificate.clear}
                >
                  Bỏ phiếu giao hàng
                </Button>
              )}
            </div>
          </div>
          {waiting && (
            <Banner variant="info">
              Có tệp đang được tải lên hoặc kiểm tra an toàn. Bạn có thể tiếp
              tục khi tệp hiện “Sẵn sàng”.
            </Banner>
          )}
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
            <Button
              className="w-full sm:w-auto"
              disabled={!canReview}
              onClick={() => {
                setTouched(true)
                setReview(true)
              }}
            >
              Xem lại trước khi gửi
            </Button>
            {!canReview && !waiting && (
              <span className="text-xs text-text-secondary">
                {certificateUnready
                  ? "Chờ phiếu giao hàng sẵn sàng, chọn tệp khác hoặc bỏ phiếu."
                  : "Cần nhập số kg và có ảnh cân đã sẵn sàng."}
              </span>
            )}
          </div>
        </>
      ) : (
        <WeighReviewStep
          detail={detail}
          side={side}
          isCorrection={Boolean(initial)}
          weight={weight}
          photoFileId={photo.fileId}
          certificateFileId={certificate.fileId}
          statement={statement}
          hash={hash}
          accepted={accepted}
          onAcceptedChange={setAccepted}
          busy={command.busy}
          error={command.error}
          onEdit={() => {
            setReview(false)
            setAccepted(false)
          }}
          onSubmit={() => void submit()}
        />
      )}
    </div>
  )
}
