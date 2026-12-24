import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { DatePicker } from "@/shared/ui/date-picker"
import { Modal } from "@/shared/ui/modal"
import { useToast } from "@/shared/ui/toast"
import {
  auditError,
  exportAuditRecordsCsv,
  type AuditSubjectType,
} from "../api/audit"
import {
  addDaysToCalendarDate,
  auditExportIctRange,
  ictTodayDateString,
} from "../lib/export-range"

export function AuditExportModal({
  open,
  onOpenChange,
  subjectType,
  openContractId,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  subjectType?: AuditSubjectType
  openContractId?: string
}) {
  const toast = useToast()
  const [exportTo, setExportTo] = useState(() => ictTodayDateString())
  const [exportFrom, setExportFrom] = useState(() =>
    addDaysToCalendarDate(ictTodayDateString(), -30)
  )
  const [onlyOpenContract, setOnlyOpenContract] = useState(false)
  const [exportBusy, setExportBusy] = useState(false)
  const [exportError, setExportError] = useState("")

  const validOpenContract = openContractId?.trim() || ""

  function close() {
    if (exportBusy) return
    setExportError("")
    onOpenChange(false)
  }

  async function handleExportCsv() {
    if (exportBusy) return
    const range = auditExportIctRange(exportFrom, exportTo)
    if ("error" in range) {
      setExportError(range.error)
      return
    }
    setExportBusy(true)
    setExportError("")
    try {
      await exportAuditRecordsCsv({
        contractId:
          onlyOpenContract && validOpenContract ? validOpenContract : undefined,
        subjectType,
        from: range.from,
        to: range.to,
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
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={exportBusy}
            onClick={close}
            className="w-full sm:w-auto"
          >
            <span>Đóng</span>
          </Button>
          <Button
            type="button"
            disabled={exportBusy}
            onClick={() => void handleExportCsv()}
            className="w-full sm:w-auto"
          >
            <span>{exportBusy ? "Đang xuất…" : "Tải tệp CSV"}</span>
          </Button>
        </div>
      }
    >
      <div className="space-y-4">
        <p className="text-meta text-text-secondary">
          Tệp CSV mã hoá UTF-8 có BOM theo ngày giờ Việt Nam (tối đa 31 ngày mỗi
          lần xuất). Mỗi lần xuất sẽ ghi thêm một bản ghi kiểm toán không xoá
          được.
        </p>
        <div className="grid gap-3 sm:grid-cols-2">
          <DatePicker
            id="audit-export-from"
            label="Từ ngày"
            value={exportFrom}
            onChange={(e) => {
              setExportFrom(e.target.value)
              setExportError("")
            }}
          />
          <DatePicker
            id="audit-export-to"
            label="Đến ngày"
            value={exportTo}
            onChange={(e) => {
              setExportTo(e.target.value)
              setExportError("")
            }}
          />
        </div>
        {validOpenContract ? (
          <Checkbox
            checked={onlyOpenContract}
            disabled={exportBusy}
            onCheckedChange={(checked) => setOnlyOpenContract(Boolean(checked))}
            label={`Chỉ xuất hợp đồng đang mở (HĐ ${validOpenContract.slice(0, 8)})`}
          />
        ) : null}
        {exportError ? (
          <Banner role="alert" variant="danger">
            {exportError}
          </Banner>
        ) : null}
      </div>
    </Modal>
  )
}
