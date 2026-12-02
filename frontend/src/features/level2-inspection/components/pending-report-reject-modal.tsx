import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"

export function PendingReportRejectModal({
  open,
  pending,
  onOpenChange,
  onConfirm,
}: {
  open: boolean
  pending: boolean
  onOpenChange: (open: boolean) => void
  onConfirm: () => void
}) {
  return (
    <Modal
      open={open}
      onOpenChange={(nextOpen) => !pending && onOpenChange(nextOpen)}
      size="sm"
      title="Từ chối báo cáo này?"
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={pending}
            onClick={() => onOpenChange(false)}
          >
            Xem lại
          </Button>
          <Button
            type="button"
            variant="destructive-solid"
            disabled={pending}
            onClick={onConfirm}
          >
            {pending ? "Đang từ chối…" : "Xác nhận từ chối"}
          </Button>
        </>
      }
    >
      <p>
        Từ chối là trạng thái cuối cho tệp báo cáo này; hồ sơ giám định vẫn tiếp
        tục chờ báo cáo hợp lệ khác.
      </p>
    </Modal>
  )
}
