import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import type { Level2Organisation } from "../api/allowlist"

export function AllowlistToggleModal({
  target,
  error,
  saving,
  onClose,
  onConfirm,
}: {
  target: Level2Organisation | null
  error: string
  saving: boolean
  onClose: () => void
  onConfirm: () => void
}) {
  return (
    <Modal
      open={target !== null}
      onOpenChange={(open) => !saving && !open && onClose()}
      size="sm"
      title={
        target?.active
          ? "Ngừng dùng tổ chức này?"
          : "Cho phép dùng lại tổ chức này?"
      }
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={saving}
            onClick={onClose}
          >
            Huỷ
          </Button>
          <Button
            type="button"
            variant={target?.active ? "destructive-solid" : "default"}
            disabled={saving}
            onClick={onConfirm}
          >
            {saving
              ? "Đang cập nhật…"
              : target?.active
                ? "Xác nhận ngừng dùng"
                : "Xác nhận dùng lại"}
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        <p>
          {target?.active
            ? `Sau khi ngừng dùng ${target.name}, hợp đồng mới sẽ không chọn được tổ chức này nữa; các hợp đồng đã ký vẫn giữ nguyên.`
            : `Cho phép chọn lại ${target?.name ?? ""} trong các hợp đồng mới.`}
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
