import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import type { MilestoneDetail } from "../api/milestones"
import type { useEvidenceSlot } from "../hooks/use-milestone"
import { displayKg } from "../lib/milestone-consent"
import { EvidenceGallery } from "./milestone-parts"

export function ForceMajeureClaimFields({
  detail,
  todayYmd,
  reportWindowDays,
  busy,
  eventKnownOn,
  onEventKnownOnChange,
  remainingText,
  onRemainingTextChange,
  lateReason,
  lateReasonError,
  onLateReasonChange,
  files,
  selectedFiles,
  onFilesChange,
  slot,
}: {
  detail: MilestoneDetail
  todayYmd: string
  reportWindowDays: number
  busy: boolean
  eventKnownOn: string
  onEventKnownOnChange: (value: string) => void
  remainingText: string
  onRemainingTextChange: (value: string) => void
  lateReason: string
  lateReasonError: string
  onLateReasonChange: (value: string) => void
  files: string[]
  selectedFiles: string[]
  onFilesChange: (next: string[]) => void
  slot: ReturnType<typeof useEvidenceSlot>
}) {
  const m = detail.milestone
  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <label
            htmlFor="fm-known-on"
            className="block text-caption font-medium text-text-primary"
          >
            Ngày bạn biết sự kiện <span className="text-danger">*</span>
          </label>
          <input
            id="fm-known-on"
            type="date"
            required
            max={todayYmd}
            disabled={busy}
            value={eventKnownOn}
            onChange={(event) => onEventKnownOnChange(event.target.value)}
            className="h-9 w-full rounded-md border border-border-strong bg-surface px-3 text-sm text-text-primary focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          />
        </div>

        <div className="space-y-1.5">
          <label
            htmlFor="fm-remaining-kg"
            className="block text-caption font-medium text-text-primary"
          >
            Khối lượng còn giao được (kg) <span className="text-danger">*</span>
          </label>
          <input
            id="fm-remaining-kg"
            type="number"
            min={0}
            max={m.committedQuantity}
            step="0.001"
            required
            disabled={busy}
            value={remainingText}
            onChange={(event) => onRemainingTextChange(event.target.value)}
            className="h-9 w-full rounded-md border border-border-strong bg-surface px-3 text-sm text-text-primary focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          />
          <p className="text-xs text-text-secondary">
            Nhập 0 nếu mất trắng, tối đa 3 chữ số thập phân (cam kết đợt:{" "}
            {displayKg(m.committedQuantity)} kg).
          </p>
        </div>
      </div>

      <div className="space-y-1.5">
        <Textarea
          id="fm-late-reason"
          label="Lý do báo trễ (tuỳ chọn)"
          maxLength={1000}
          disabled={busy}
          value={lateReason}
          error={lateReasonError}
          placeholder="Nhập lý do nếu báo sau hạn thông thường để Trọng tài viên xem xét…"
          onChange={(event) => onLateReasonChange(event.target.value)}
        />
        <p className="text-xs text-text-secondary">
          Không bắt buộc nếu còn trong hạn báo ({reportWindowDays} ngày làm việc
          kể từ ngày biết sự kiện); hệ thống sẽ kiểm tra và yêu cầu nhập nếu đã
          quá hạn.
        </p>
      </div>

      {files.length > 0 && (
        <div className="space-y-2">
          <EvidenceGallery detail={detail} role="SELLER" fileIds={files} />
          <Button
            type="button"
            variant="ghost"
            disabled={busy}
            onClick={() => onFilesChange([])}
          >
            Bỏ các tệp đã chọn
          </Button>
        </div>
      )}

      {files.length < 10 && (
        <EvidenceUploader
          label="Bằng chứng bất khả kháng (1–10 tệp: giấy xác nhận xã/huyện, ảnh, tin tức)"
          value={slot.item}
          onSelect={slot.select}
          disabled={busy || slot.pending}
        />
      )}

      {slot.item && !slot.pending && (
        <Button
          type="button"
          variant="outline"
          disabled={busy}
          onClick={() => {
            if (slot.fileId) onFilesChange(selectedFiles)
            slot.clear()
          }}
        >
          {slot.fileId ? "Giữ tệp và chọn thêm" : "Bỏ tệp này"}
        </Button>
      )}
    </>
  )
}

export function ForceMajeureClaimConfirmModal({
  open,
  onOpenChange,
  busy,
  error,
  milestoneIndex,
  parsedRemaining,
  onSubmit,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  busy: boolean
  error: string
  milestoneIndex: number
  parsedRemaining: number
  onSubmit: () => void
}) {
  return (
    <Modal
      open={open}
      onOpenChange={(next) => !busy && onOpenChange(next)}
      title="Xác nhận gửi yêu cầu bất khả kháng?"
      footer={
        <>
          <Button
            variant="outline"
            disabled={busy}
            onClick={() => onOpenChange(false)}
          >
            Xem lại
          </Button>
          <Button disabled={busy} onClick={onSubmit}>
            {busy ? "Đang gửi…" : "Gửi yêu cầu"}
          </Button>
        </>
      }
    >
      <div className="space-y-2.5">
        <p>
          Đợt {milestoneIndex} sẽ chuyển sang trạng thái{" "}
          <strong className="text-text-primary">Chờ xét bất khả kháng</strong>{" "}
          với khối lượng còn giao được{" "}
          <strong className="text-text-primary">
            {displayKg(parsedRemaining)} kg
          </strong>
          .
        </p>
        <p className="text-sm text-text-secondary">
          Hạn giao tạm dừng trong lúc chờ xét; tiền đợt vẫn khoá đúng lịch. Nếu
          được duyệt với 0 kg thì đợt kết thúc hoàn tiền mua; nếu còn giao được
          thì đợt tiếp tục với cam kết mới và phần thiếu được miễn phạt.
        </p>
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </div>
    </Modal>
  )
}
