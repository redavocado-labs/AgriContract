import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DatePicker } from "@/shared/ui/date-picker"
import { Modal } from "@/shared/ui/modal"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { auditError, exportAuditRecordsCsv } from "../api/audit"

export function AuditExportModal({
  open,
  onOpenChange,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
}) {
  const toast = useToast()
  const [exportFrom, setExportFrom] = useState(() => {
    const d = new Date()
    d.setUTCDate(d.getUTCDate() - 30)
    return d.toISOString().slice(0, 10)
  })
  const [exportTo, setExportTo] = useState(() =>
    new Date().toISOString().slice(0, 10)
  )
  const [exportContractId, setExportContractId] = useState("")
  const [exportBusy, setExportBusy] = useState(false)
  const [exportError, setExportError] = useState("")

  function close() {
    if (exportBusy) return
    setExportError("")
    onOpenChange(false)
  }

  async function handleExportCsv() {
    if (exportBusy) return
    if (!exportFrom || !exportTo || exportTo < exportFrom) {
      setExportError("Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu.")
      return
    }
    setExportBusy(true)
    setExportError("")
    try {
      await exportAuditRecordsCsv({
        contractId: exportContractId.trim() || undefined,
        from: `${exportFrom}T00:00:00Z`,
        to: `${exportTo}T23:59:59Z`,
      })
      toast.add({
        title: "Đã xuất tệp CSV nhật ký bằng chứng",
        type: "success",
      })
      onOpenChange(false)
    } catch (failure) {
      setExportError(auditError(failure))
    } finally {
      setExportBusy(false)
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={(next) => {
        if (exportBusy) return
        if (!next) setExportError("")
        onOpenChange(next)
      }}
      title="Xuất CSV nhật ký bằng chứng"
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={exportBusy}
            onClick={close}
          >
            <span>Đóng</span>
          </Button>
          <Button
            type="button"
            disabled={exportBusy}
            onClick={() => void handleExportCsv()}
          >
            <span>{exportBusy ? "Đang xuất…" : "Tải tệp CSV"}</span>
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <p className="text-meta text-text-secondary">
          Tệp CSV mã hoá UTF-8 có BOM để mở đúng tiếng Việt trong Excel. Mỗi
          lần xuất sẽ ghi thêm một bản ghi kiểm toán không xoá được.
        </p>
        <div className="grid gap-3 sm:grid-cols-2">
          <DatePicker
            id="audit-export-from"
            label="Từ ngày"
            value={exportFrom}
            onChange={(e) => setExportFrom(e.target.value)}
          />
          <DatePicker
            id="audit-export-to"
            label="Đến ngày"
            value={exportTo}
            onChange={(e) => setExportTo(e.target.value)}
          />
        </div>
        <TextInput
          id="audit-export-contract"
          label="Mã hợp đồng (tuỳ chọn)"
          placeholder="Để trống để xuất toàn hệ thống"
          value={exportContractId}
          onChange={(e) => setExportContractId(e.target.value)}
        />
        {exportError ? (
          <Banner role="alert" variant="danger">
            {exportError}
          </Banner>
        ) : null}
      </div>
    </Modal>
  )
}
